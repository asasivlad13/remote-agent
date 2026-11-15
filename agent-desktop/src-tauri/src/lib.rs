
use serde_json::{json, Value};
use std::env;
use std::fs;
use std::path::PathBuf;
use std::process::Command;
use std::sync::Mutex;
use std::thread;
use std::time::{Duration, Instant};
use tauri::State;

struct RenameState {
    lock: Mutex<()>,
}

fn agent_directory() -> Result<PathBuf, String> {
    let appdata = env::var_os("APPDATA")
        .ok_or_else(|| "Не удалось определить каталог APPDATA".to_string())?;

    Ok(PathBuf::from(appdata).join("RemotePcAgent"))
}

fn is_agent_process_running(pid: u64) -> bool {
    if pid == 0 {
        return false;
    }

    let filter = format!("PID eq {}", pid);

    let output = match Command::new("tasklist")
        .args(["/FI", &filter, "/FO", "CSV", "/NH"])
        .output()
    {
        Ok(output) if output.status.success() => output,
        _ => return false,
    };

    let stdout = String::from_utf8_lossy(&output.stdout);

    stdout.lines().any(|line| {
        let mut columns = line.split(',');

        let process_name = columns
            .next()
            .unwrap_or("")
            .trim()
            .trim_matches('"');

        let process_id = columns
            .next()
            .unwrap_or("")
            .trim()
            .trim_matches('"');

        let java_process = process_name.eq_ignore_ascii_case("java.exe")
            || process_name.eq_ignore_ascii_case("javaw.exe");

        java_process && process_id.parse::<u64>().ok() == Some(pid)
    })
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
        .plugin(tauri_plugin_opener::init())
        .invoke_handler(tauri::generate_handler![
            get_agent_status,
            rename_pc
        ])
        .run(tauri::generate_context!())
        .expect("error while running tauri application");
}
