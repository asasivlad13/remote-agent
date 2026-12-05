use serde_json::{json, Value};
use std::env;
use std::fs;
use std::path::PathBuf;
use std::process::{Child, Command, Stdio};
use std::io::Write;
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

fn resource_file(
    app: &tauri::AppHandle,
    candidates: &[&str],
) -> Result<PathBuf, String> {
    let resource_dir = app.path()
        .resource_dir()
        .map_err(|error| format!("Не удалось определить каталог ресурсов: {}", error))?;

    for candidate in candidates {
        let path = resource_dir.join(candidate);
        if path.is_file() {
            return Ok(path);
        }
    }

    let development_dir = PathBuf::from(env!("CARGO_MANIFEST_DIR"))
        .join("resources");

    for candidate in candidates {
        let path = development_dir.join(candidate);
        if path.is_file() {
            return Ok(path);
        }
    }

    Err(format!(
        "Не найден встроенный ресурс. Проверены пути: {:?}",
        candidates
    ))
}
fn agent_jar_path(app: &tauri::AppHandle) -> Result<PathBuf, String> {
    resource_file(
        app,
        &[
            "agent/remote-agent.jar",
            "agent/remote-agent-1.0-SNAPSHOT.jar",
            "resources/agent/remote-agent-1.0-SNAPSHOT.jar",
        ],
    )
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

    (command_line.contains("remote-agent-1.0-SNAPSHOT.jar") || command_line.contains("remote-agent.jar"))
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

fn start_agent(
    app: &tauri::AppHandle,
    state: &AgentProcessState,
    token: &str,
) -> Result<(), String> {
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
            return Err("Java Agent уже запущен".to_string());
        }

        *child_guard = None;
    }

    if let Some(pid) = existing_agent_pid() {
        return Err(format!("Обнаружен запущенный экземпляр Java Agent, PID={}", pid));
    }

    let jar_path = agent_jar_path(app)?;

    let java_path = resource_file(
        app,
        &[
            "java/bin/java.exe",
            "java/jre/bin/java.exe",
            "resources/java/jre/bin/java.exe",
        ],
    )?;

    let gst_launch_path = resource_file(
        app,
        &[
            "gstreamer/bin/gst-launch-1.0.exe",
            "resources/gstreamer/bin/gst-launch-1.0.exe",
        ],
    )?;

    let gst_bin = gst_launch_path
        .parent()
        .ok_or_else(|| "Не удалось определить каталог GStreamer".to_string())?;

    let gst_root = gst_bin
        .parent()
        .ok_or_else(|| "Не удалось определить корневой каталог GStreamer".to_string())?;

    let plugin_dir = gst_root.join("lib").join("gstreamer-1.0");
    let scanner = gst_root
        .join("libexec")
        .join("gstreamer-1.0")
        .join("gst-plugin-scanner.exe");

    let working_directory = jar_path
        .parent()
        .ok_or_else(|| "Не удалось определить каталог Java Agent".to_string())?;

    let directory = agent_directory()?;

    fs::create_dir_all(&directory)
        .map_err(|error| format!("Не удалось создать каталог агента: {}", error))?;

    clear_agent_ipc(&directory)?;
    clear_device_credential()?;

    let mut paths = vec![
        gst_bin.to_path_buf(),
        gst_root.join("lib"),
    ];

    if let Some(existing_path) = env::var_os("PATH") {
        paths.extend(env::split_paths(&existing_path));
    }

    let system_path = env::join_paths(paths)
        .map_err(|error| format!("Ошибка формирования PATH: {}", error))?;

    let jar_name = jar_path
        .file_name()
        .ok_or_else(|| "Не удалось определить имя JAR-файла".to_string())?;

    let mut child = Command::new(java_path)
        .arg("-jar")
        .arg(jar_name)
        .current_dir(working_directory)
        .env("PATH", system_path)
        .env("GST_LAUNCH_PATH", &gst_launch_path)
        .env("GST_PLUGIN_PATH", &plugin_dir)
        .env("GST_PLUGIN_PATH_1_0", &plugin_dir)
        .env("GST_PLUGIN_SYSTEM_PATH_1_0", &plugin_dir)
        .env("GST_PLUGIN_SCANNER", &scanner)
        .env("GST_REGISTRY", directory.join("gstreamer-registry.bin"))
        .env("GST_REGISTRY_1_0", directory.join("gstreamer-registry.bin"))
        .creation_flags(0x08000000)
        .stdin(Stdio::piped())
        .spawn()
        .map_err(|error| format!("Не удалось запустить Java Agent: {}", error))?;

    let transfer_result = match child.stdin.take() {
        Some(mut stdin) => {
            stdin.write_all(format!("{}\n", token).as_bytes())
        }
        None => Err(std::io::Error::other("Поток stdin недоступен")),
    };

    if let Err(error) = transfer_result {
        let _ = child.kill();
        let _ = child.wait();

        return Err(format!(
            "Не удалось передать токен Java Agent: {}",
            error
        ));
    }

    println!("Java Agent запущен, PID={}", child.id());

    *child_guard = Some(child);

    Ok(())
}

const API_BASE_URL: &str = "http://127.0.0.1:8080";

async fn auth_request(
    endpoint: &str,
    payload: Value,
) -> Result<Value, String> {
    let client = reqwest::Client::builder()
        .timeout(Duration::from_secs(15))
        .redirect(reqwest::redirect::Policy::none())
        .build()
        .map_err(|_| "Не удалось создать HTTP-клиент".to_string())?;

    let response = client
        .post(format!("{}{}", API_BASE_URL, endpoint))
        .json(&payload)
        .send()
        .await
        .map_err(|_| "Не удалось подключиться к серверу".to_string())?;

    let status = response.status();

    if !status.is_success() {
        let data = response.json::<Value>().await.unwrap_or(Value::Null);

        let message = data["message"]
            .as_str()
            .or_else(|| data["detail"].as_str())
            .filter(|value| !value.trim().is_empty())
            .unwrap_or("");

        let translated = match message {
            "Invalid credentials" => "Неверная электронная почта или пароль",
            "Email is not verified" => "Подтвердите электронную почту",
            "Account is blocked" => "Аккаунт заблокирован",
            "Account is disabled" => "Аккаунт отключён",
            "Account is not active" => "Аккаунт не активирован",
            "Email already exists" => "Аккаунт с такой почтой уже существует",
            "Invalid email" => "Некорректная электронная почта",
            "Passwords do not match" => "Пароли не совпадают",
            "Password must contain at least 12 characters" => "Пароль должен содержать не менее 12 символов",
            "Password is too long" => "Пароль слишком длинный",
            "Password is too long for the current password encoder" => "Пароль превышает допустимый размер",
            "Password must contain lowercase and uppercase letters, a digit and a special character" => "Пароль должен содержать строчные и заглавные буквы, цифру и специальный символ",
            "Password must not be the same as email" => "Пароль не должен совпадать с электронной почтой",
            "Password is too common" => "Пароль слишком простой",
            "Invalid verification token" => "Некорректный токен подтверждения",
            "Verification token has expired" => "Срок действия токена истёк",
            "Verification token has already been used" => "Токен уже использован",
            "Verification token has been revoked" => "Токен отозван",
            "Too many failed attempts. Try again in 15 minutes." => "Слишком много попыток. Повторите через 15 минут",
            "Too many attempts. Try again later." => "Слишком много попыток. Повторите позже",
            _ => match status.as_u16() {
                400 => "Проверьте правильность введённых данных",
                401 => "Неверная электронная почта или пароль",
                403 => "Сервер отклонил запрос. Проверьте состояние аккаунта",
                409 => "Конфликт данных",
                429 => "Слишком много запросов. Повторите позже",
                500..=599 => "Внутренняя ошибка сервера",
                _ => "Не удалось выполнить запрос",
            },
        };

        return Err(translated.to_string());
    }

    response
        .json::<Value>()
        .await
        .map_err(|_| "Некорректный ответ сервера".to_string())
}

#[tauri::command]
async fn forgot_password_command(
    email: String,
) -> Result<(), String> {
    auth_request(
        "/auth/forgot-password",
        serde_json::json!({
            "email": email
        }),
    )
    .await?;

    Ok(())
}

#[tauri::command]
async fn reset_password_command(
    token: String,
    new_password: String,
    confirm_password: String,
) -> Result<(), String> {
    auth_request(
        "/auth/reset-password",
        serde_json::json!({
            "token": token,
            "newPassword": new_password,
            "confirmPassword": confirm_password
        }),
    )
    .await?;

    Ok(())
}

#[tauri::command]
async fn login_command(
    app: tauri::AppHandle,
    state: State<'_, AgentProcessState>,
    email: String,
    password: String,
) -> Result<(), String> {
    if email.trim().is_empty() || password.is_empty() {
        return Err("Введите электронную почту и пароль".to_string());
    }

    let data = auth_request(
        "/auth/login",
        json!({
            "email": email.trim(),
            "password": password
        }),
    ).await?;

    let token = data["token"]
        .as_str()
        .filter(|value| !value.trim().is_empty())
        .ok_or_else(|| "Сервер не вернул токен авторизации".to_string())?;

    start_agent(&app, &state, token)
}

#[tauri::command]
async fn register_command(
    email: String,
    display_name: String,
    password: String,
    confirm_password: String,
) -> Result<Value, String> {
    auth_request(
        "/auth/register",
        json!({
            "email": email.trim(),
            "displayName": display_name.trim(),
            "password": password,
            "confirmPassword": confirm_password
        }),
    ).await
}

#[tauri::command]
async fn verify_email_command(
    token: String,
) -> Result<(), String> {
    auth_request(
        "/auth/verify-email",
        json!({
            "token": token.trim()
        }),
    ).await?;

    Ok(())
}

fn clear_device_credential() -> Result<(), String> {
    let directory = match env::var_os("LOCALAPPDATA") {
        Some(path) if !path.is_empty() => {
            PathBuf::from(path).join("RemotePcAgent")
        }
        _ => {
            let home = env::var_os("USERPROFILE")
                .ok_or_else(|| "Не удалось определить каталог пользователя".to_string())?;

            PathBuf::from(home).join(".remote-pc-agent")
        }
    };

    match fs::remove_file(directory.join("device.credential")) {
        Ok(()) => Ok(()),
        Err(error) if error.kind() == std::io::ErrorKind::NotFound => Ok(()),
        Err(error) => Err(format!(
            "Не удалось удалить локальные авторизационные данные: {}",
            error
        )),
    }
}


fn clear_agent_ipc(directory: &PathBuf) -> Result<(), String> {
    for name in [
        "agent-stop-request.json",
        "agent-status.json",
        "pc-rename-request.json",
        "pc-rename-processing.json",
        "pc-rename-result.json",
        "pc-rename-request.tmp",
    ] {
        match fs::remove_file(directory.join(name)) {
            Ok(()) => {}
            Err(error) if error.kind() == std::io::ErrorKind::NotFound => {}
            Err(error) => {
                return Err(format!("Не удалось удалить {}: {}", name, error));
            }
        }
    }

    Ok(())
}

#[tauri::command]
async fn stop_agent_command(
    state: State<'_, AgentProcessState>,
) -> Result<(), String> {
    stop_agent(&state)
}

fn stop_agent(state: &AgentProcessState) -> Result<(), String> {
    let mut child_guard = state
        .child
        .lock()
        .map_err(|_| "Не удалось получить блокировку процесса агента".to_string())?;

    let directory = agent_directory()?;

    if let Some(child) = child_guard.as_mut() {
        let running = child.try_wait()
            .map_err(|error| format!("Ошибка проверки процесса: {}", error))?
            .is_none();

        if running {
            let stop_path = directory.join("agent-stop-request.json");

            let requested = fs::create_dir_all(&directory)
                .and_then(|_| fs::write(&stop_path, "{}"))
                .is_ok();

            let deadline = Instant::now() + Duration::from_secs(20);

            if requested {
                loop {
                    match child.try_wait() {
                        Ok(Some(_)) => break,
                        Ok(None) => {}
                        Err(_) => break,
                    }

                    if Instant::now() >= deadline {
                        break;
                    }

                    thread::sleep(Duration::from_millis(200));
                }
            }

            if child.try_wait()
                .map_err(|error| format!("Ошибка проверки процесса: {}", error))?
                .is_none()
            {
                if let Err(error) = child.kill() {
                    if child.try_wait()
                        .map_err(|error| format!("Ошибка проверки процесса: {}", error))?
                        .is_none()
                    {
                        return Err(format!("Не удалось остановить Java Agent: {}", error));
                    }
                }
            }

            child.wait()
                .map_err(|error| format!("Ошибка завершения Java Agent: {}", error))?;
        }

        *child_guard = None;
    }

    if existing_agent_pid().is_some() {
        return Err("Обнаружен другой запущенный экземпляр агента".to_string());
    }

    clear_agent_ipc(&directory)?;
    clear_device_credential()?;

    println!("Java Agent остановлен");

    Ok(())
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
            "registrationError": null,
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
        "registrationError": status["registrationError"].as_str(),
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
            login_command,
            register_command,
            verify_email_command,
            forgot_password_command,
            reset_password_command,
            stop_agent_command,
            rename_pc
        ])
        .build(tauri::generate_context!())
        .expect("error while building tauri application")
        .run(|app_handle, event| {
            if let tauri::RunEvent::Exit = event {
                let state = app_handle.state::<AgentProcessState>();
                if let Err(error) = stop_agent(&state) {
                    eprintln!("Ошибка остановки Java Agent: {}", error);
                }
            }
        });
}
