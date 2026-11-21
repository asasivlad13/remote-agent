use serde_json::{json, Value};
use std::env;
use std::fs;
use std::path::PathBuf;
use std::process::{Child, Command};
use std::os::windows::process::CommandExt;
use std::sync::Mutex;
use std::thread;
use std::time::{Duration, Instant};
use tauri::{Manager, State};

struct RenameState {
    lock: Mutex<()>,
}

#[derive(Default)]
struct AgentProcessState {
    child: Mutex<Option<Child>>,
}

fn agent_directory() -> Result<PathBuf, String> {
    let appdata = env::var_os("APPDATA")
        .ok_or_else(|| "Не удалось определить каталог APPDATA".to_string())?;

    Ok(PathBuf::from(appdata).join("RemotePcAgent"))
}

fn agent_jar_path() -> Result<PathBuf, String> {
    let path = PathBuf::from(env!("CARGO_MANIFEST_DIR"))
        .join("../..")
        .join("target")
        .join("remote-agent-1.0-SNAPSHOT.jar");

    if !path.is_file() {
        return Err(format!("Не найден JAR Java Agent: {}", path.display()));
    }

    Ok(path)
}

fn is_agent_process_running(pid: u64) -> bool {
    if pid == 0 {
        return false;
    }

    let script = format!(
        "(Get-CimInstance Win32_Process -Filter 'ProcessId = {}' | Select-Object -ExpandProperty CommandLine)",
        pid
    );

    let output = match Command::new("powershell.exe")
        .args(["-NoProfile", "-NonInteractive", "-Command", &script])
        .creation_flags(0x08000000)
        .output()
    {
        Ok(output) if output.status.success() => output,
        _ => return false,
    };

    let command_line = String::from_utf8_lossy(&output.stdout);

    command_line.contains("remote-agent-1.0-SNAPSHOT.jar")
        || command_line.contains("com.agent.AgentApplication")
}

fn existing_agent_pid() -> Option<u64> {
    let directory = agent_directory().ok()?;
    let contents = fs::read_to_string(directory.join("agent-status.json")).ok()?;
    let status: Value = serde_json::from_str(&contents).ok()?;

    if status["schemaVersion"].as_u64() != Some(1) {
        return None;
    }

    let pid = status["processId"].as_u64()?;

    if is_agent_process_running(pid) {
        Some(pid)
    } else {
        None
    }
}

fn start_agent(state: &AgentProcessState) -> Result<(), String> {
    let mut child_guard = state
        .child
        .lock()
        .map_err(|_| "Не удалось получить блокировку процесса агента".to_string())?;

    if let Some(child) = child_guard.as_mut() {
        if child
            .try_wait()
            .map_err(|error| format!("Ошибка проверки Java Agent: {}", error))?
            .is_none()
        {
            return Ok(());
        }

        *child_guard = None;
    }

    if let Some(pid) = existing_agent_pid() {
        println!("Java Agent уже запущен, PID={}", pid);
        return Ok(());
    }

    let jar_path = agent_jar_path()?;

    let working_directory = jar_path
        .parent()
        .ok_or_else(|| "Не удалось определить каталог Java Agent".to_string())?;

    let child = Command::new(r"C:\Program Files\Java\jdk-17\bin\javaw.exe")
        .arg("-jar")
        .arg(&jar_path)
        .current_dir(working_directory)
        .spawn()
        .map_err(|error| format!("Не удалось запустить Java Agent: {}", error))?;

    println!("Java Agent запущен, PID={}", child.id());

    *child_guard = Some(child);

    Ok(())
}

fn stop_agent(state: &AgentProcessState) {
    let mut child_guard = match state.child.lock() {
        Ok(guard) => guard,
        Err(_) => return,
    };

    let Some(child) = child_guard.as_mut() else {
        return;
    };

    let directory = match agent_directory() {
        Ok(directory) => directory,
        Err(_) => return,
    };

    if fs::create_dir_all(&directory).is_err() {
        return;
    }

    let stop_path = directory.join("agent-stop-request.json");

    if fs::write(&stop_path, "{}").is_err() {
        return;
    }

    let deadline = Instant::now() + Duration::from_secs(20);

    loop {
        match child.try_wait() {
            Ok(Some(status)) => {
                println!("Java Agent завершён: {}", status);
                *child_guard = None;
                return;
            }
            Ok(None) => {}
            Err(error) => {
                println!("Ошибка ожидания Java Agent: {}", error);
                break;
            }
        }

        if Instant::now() >= deadline {
            break;
        }

        thread::sleep(Duration::from_millis(200));
    }

    println!("Java Agent не завершился вовремя, выполняется принудительная остановка");

    let _ = child.kill();
    let _ = child.wait();

    *child_guard = None;
}

#[tauri::command]
fn get_agent_status() -> Value {
    let unavailable = || {
        json!({
            "available": false,
            "pcName": null,
            "pcId": null,
            "websocketConnected": false,
            "registrationConfirmed": false,
            "videoRequested": false,
            "videoRunning": false,
            "processId": null,
            "updatedAt": null
        })
    };

    let directory = match agent_directory() {
        Ok(directory) => directory,
        Err(_) => return unavailable(),
    };

    let contents = match fs::read_to_string(directory.join("agent-status.json")) {
        Ok(contents) => contents,
        Err(_) => return unavailable(),
    };

    let status: Value = match serde_json::from_str(&contents) {
        Ok(value) => value,
        Err(_) => return unavailable(),
    };

    if status["schemaVersion"].as_u64() != Some(1) {
        return unavailable();
    }

    let pid = match status["processId"].as_u64() {
        Some(pid) if pid > 0 => pid,
        _ => return unavailable(),
    };

    let running = is_agent_process_running(pid);

    let pc_id = status["pcId"]
        .as_u64()
        .filter(|id| *id > 0);

    json!({
        "available": running,
        "pcName": status["pcName"].as_str(),
        "pcId": if running { pc_id } else { None },
        "websocketConnected": running
            && status["websocketConnected"].as_bool() == Some(true),
        "registrationConfirmed": running
            && status["registrationConfirmed"].as_bool() == Some(true),
        "videoRequested": running
            && status["videoRequested"].as_bool() == Some(true),
        "videoRunning": running
            && status["videoRunning"].as_bool() == Some(true),
        "processId": pid,
        "updatedAt": status["updatedAt"].as_str()
    })
}

#[tauri::command]
fn rename_pc(
    state: State<'_, RenameState>,
    request_id: String,
    name: String,
) -> Result<Value, String> {
    let _guard = state
        .lock
        .lock()
        .map_err(|_| "Не удалось получить блокировку переименования".to_string())?;

    let normalized_name = name.trim();

    if normalized_name.is_empty() || normalized_name.chars().count() > 100 {
        return Err("Название должно содержать от 1 до 100 символов".to_string());
    }

    if request_id.is_empty()
        || request_id.len() > 64
        || !request_id
            .chars()
            .all(|character| character.is_ascii_alphanumeric() || character == '-')
    {
        return Err("Некорректный идентификатор запроса".to_string());
    }

    let directory = agent_directory()?;

    fs::create_dir_all(&directory)
        .map_err(|error| format!("Не удалось создать каталог IPC: {}", error))?;

    let request_path = directory.join("pc-rename-request.json");
    let result_path = directory.join("pc-rename-result.json");
    let processing_path = directory.join("pc-rename-processing.json");

    if request_path.exists() || processing_path.exists() {
        return Err("Предыдущий запрос переименования ещё обрабатывается".to_string());
    }

    let request = json!({
        "requestId": request_id,
        "name": normalized_name
    });

    let temp_path = directory.join("pc-rename-request.tmp");

    let request_data = serde_json::to_vec(&request)
        .map_err(|error| format!("Ошибка формирования запроса: {}", error))?;

    fs::write(&temp_path, request_data)
        .map_err(|error| format!("Не удалось записать запрос: {}", error))?;

    if let Err(error) = fs::rename(&temp_path, &request_path) {
        let _ = fs::remove_file(&temp_path);
        return Err(format!("Не удалось передать запрос агенту: {}", error));
    }

    let deadline = Instant::now() + Duration::from_secs(35);

    loop {
        if Instant::now() >= deadline {
            return Err("Время ожидания ответа агента истекло".to_string());
        }

        if let Ok(contents) = fs::read_to_string(&result_path) {
            if let Ok(result) = serde_json::from_str::<Value>(&contents) {
                if result["requestId"].as_str() == Some(request_id.as_str()) {
                    let _ = fs::remove_file(&result_path);

                    if result["success"].as_bool() == Some(true) {
                        return Ok(json!({
                            "success": true,
                            "name": result["name"].as_str().unwrap_or(normalized_name)
                        }));
                    }

                    return Err(
                        result["error"]
                            .as_str()
                            .unwrap_or("Не удалось изменить название компьютера")
                            .to_string()
                    );
                }
            }
        }

        thread::sleep(Duration::from_millis(200));
    }
}

#[cfg_attr(mobile, tauri::mobile_entry_point)]
pub fn run() {
    tauri::Builder::default()
        .manage(RenameState {
            lock: Mutex::new(()),
        })
        .manage(AgentProcessState::default())
        .plugin(tauri_plugin_opener::init())
        .invoke_handler(tauri::generate_handler![
            get_agent_status,
            rename_pc
        ])
        .setup(|app| {
            let state = app.state::<AgentProcessState>();

            if let Err(error) = start_agent(&state) {
                eprintln!("Ошибка запуска Java Agent: {}", error);
            }

            Ok(())
        })
        .build(tauri::generate_context!())
        .expect("error while building tauri application")
        .run(|app_handle, event| {
            if let tauri::RunEvent::Exit = event {
                let state = app_handle.state::<AgentProcessState>();
                stop_agent(&state);
            }
        });
}
