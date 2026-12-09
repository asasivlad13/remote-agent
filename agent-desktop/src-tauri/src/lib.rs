mod backend_config;

use serde_json::{json, Value};
use std::env;
use std::fs;
use std::path::PathBuf;
use std::process::{Child, Command, Stdio};
use std::io::Write;
use std::os::windows::process::CommandExt;
use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::Mutex;
use std::thread;
use std::time::{Duration, Instant};
use tauri::{Manager, State};
use tauri_plugin_autostart::ManagerExt;
use tauri::menu::{Menu, MenuItem};
use tauri::tray::{
    MouseButton, MouseButtonState, TrayIconBuilder, TrayIconEvent,
};

struct RenameState {
    lock: Mutex<()>,
}

#[derive(Default)]
struct AgentProcessState {
    child: Mutex<Option<Child>>,
    exiting: AtomicBool,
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
    backend_url: &str,
    startup: &Value,
) -> Result<(), String> {
    let mut child_guard = state
        .child
        .lock()
        .map_err(|_| "Не удалось получить блокировку процесса агента".to_string())?;

    if state.exiting.load(Ordering::Acquire) {
        return Err("Приложение завершает работу".to_string());
    }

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

    if startup["mode"].as_str() == Some("login") {
        clear_saved_authorization()?;

        if startup["remember"].as_bool() == Some(true) {
            let email = startup["email"].as_str()
                .ok_or_else(|| "Не указан аккаунт".to_string())?;
            save_remembered_account(email, backend_url)?;
        }
    }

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
        .env("REMODESK_BACKEND_URL", backend_url)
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
            stdin.write_all(format!("{}\n", startup).as_bytes())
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

async fn auth_request(
    backend_url: &str,
    endpoint: &str,
    payload: Value,
) -> Result<Value, String> {
    let client = reqwest::Client::builder()
        .timeout(Duration::from_secs(15))
        .redirect(reqwest::redirect::Policy::none())
        .build()
        .map_err(|_| "Не удалось создать HTTP-клиент".to_string())?;

    let response = client
        .post(format!("{}{}", backend_url, endpoint))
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
            "Display name is required" => "Введите ваше имя",
            "Display name is too long" => "Имя должно содержать не более 100 символов",
            "Email is required" => "Введите электронную почту",
            "Email delivery is not configured" => "Отправка писем временно недоступна",
            "Email delivery failed" => "Не удалось отправить письмо. Попробуйте позже",
            "Public web URL is not configured correctly" => "Почтовый сервис временно недоступен",
            "Too many email requests. Try again later." => "Слишком много запросов на отправку писем. Попробуйте позже",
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
        &backend_config::load()?,
        "/auth/forgot-password",
        serde_json::json!({
            "email": email
        }),
    )
    .await?;

    Ok(())
}

#[tauri::command]
async fn resend_verification_command(
    email: String,
) -> Result<(), String> {
    auth_request(
        &backend_config::load()?,
        "/auth/resend-verification",
        json!({
            "email": email.trim()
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
    remember: bool,
) -> Result<(), String> {
    let email = email.trim().to_lowercase();
    if email.is_empty() || email.len() > 254 || email.contains(['\n', '\r']) || password.is_empty() {
        return Err("Введите электронную почту и пароль".to_string());
    }

    let backend_url = backend_config::load()?;
    let data = auth_request(
        &backend_url,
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

    start_agent(&app, &state, &backend_url, &json!({
        "mode": "login",
        "email": email,
        "token": token,
        "remember": remember
    }))
}

#[tauri::command]
async fn restore_session_command(
    app: tauri::AppHandle,
    state: State<'_, AgentProcessState>,
) -> Result<Option<String>, String> {
    let directory = saved_authorization_directory()?;
    let metadata_path = directory.join("remembered-account.json");
    let credential_path = directory.join("device.credential.dpapi");

    if !credential_path.is_file() || !metadata_path.is_file() {
        disable_autostart_if_enabled(&app)?;
        return Ok(None);
    }

    let metadata = fs::metadata(&metadata_path)
        .map_err(|_| "Не удалось прочитать сохранённый аккаунт".to_string())?;
    if metadata.len() > 4096 {
        return Err("Некорректные данные сохранённого аккаунта".to_string());
    }

    let contents = fs::read_to_string(&metadata_path)
        .map_err(|_| "Не удалось прочитать сохранённый аккаунт".to_string())?;
    let data: Value = serde_json::from_str(&contents)
        .map_err(|_| "Некорректные данные сохранённого аккаунта".to_string())?;
    let backend_url = backend_config::load()?;
    if !backend_config::matches_remembered(&data, &backend_url) {
        disable_autostart_if_enabled(&app)?;
        return Ok(None);
    }

    let email = data["email"].as_str()
        .filter(|value| !value.is_empty() && value.len() <= 254
            && !value.contains(['\n', '\r']))
        .ok_or_else(|| "Некорректные данные сохранённого аккаунта".to_string())?
        .to_string();

    start_agent(&app, &state, &backend_url, &json!({
        "mode": "restore",
        "email": &email
    }))?;

    Ok(Some(email))
}

#[tauri::command]
async fn register_command(
    email: String,
    display_name: String,
    password: String,
    confirm_password: String,
) -> Result<Value, String> {
    auth_request(
        &backend_config::load()?,
        "/auth/register",
        json!({
            "email": email.trim(),
            "displayName": display_name.trim(),
            "password": password,
            "confirmPassword": confirm_password
        }),
    ).await
}

fn saved_authorization_directory() -> Result<PathBuf, String> {
    let base = env::var_os("LOCALAPPDATA")
        .filter(|value| !value.is_empty())
        .ok_or_else(|| "Не удалось определить каталог LOCALAPPDATA".to_string())?;
    Ok(PathBuf::from(base).join("RemotePcAgent"))
}

fn save_remembered_account(email: &str, backend_url: &str) -> Result<(), String> {
    let directory = saved_authorization_directory()?;
    fs::create_dir_all(&directory)
        .map_err(|error| format!("Не удалось создать каталог авторизации: {}", error))?;

    let data = json!({ "email": email, "backendUrl": backend_url });
    let temporary = directory.join("remembered-account.tmp");
    let destination = directory.join("remembered-account.json");

    fs::write(&temporary, data.to_string())
        .map_err(|error| format!("Не удалось сохранить аккаунт: {}", error))?;
    if let Err(error) = fs::rename(&temporary, &destination) {
        let _ = fs::remove_file(&temporary);
        return Err(format!("Не удалось сохранить аккаунт: {}", error));
    }
    Ok(())
}

fn clear_saved_authorization() -> Result<(), String> {
    let directory = saved_authorization_directory()?;
    for name in [
        "remembered-account.json",
        "device.credential.dpapi",
        "remembered-account.tmp",
    ] {
        match fs::remove_file(directory.join(name)) {
            Ok(()) => {},
            Err(error) if error.kind() == std::io::ErrorKind::NotFound => {},
            Err(error) => return Err(format!(
                "Не удалось удалить сохранённую авторизацию: {}", error
            )),
        }
    }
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

fn disable_autostart_if_enabled(app: &tauri::AppHandle) -> Result<(), String> {
    if cfg!(debug_assertions) {
        return Ok(());
    }

    let manager = app.autolaunch();
    if manager.is_enabled().map_err(|error| error.to_string())? {
        manager.disable().map_err(|error| error.to_string())?;
    }
    Ok(())
}

fn can_enable_autostart() -> Result<bool, String> {
    if cfg!(debug_assertions) {
        return Ok(false);
    }

    let directory = saved_authorization_directory()?;
    Ok(directory.join("remembered-account.json").is_file()
        && directory.join("device.credential.dpapi").is_file()
        && get_agent_status()["registrationConfirmed"].as_bool() == Some(true))
}

#[tauri::command]
fn get_autostart_status(app: tauri::AppHandle) -> Result<Value, String> {
    let supported = !cfg!(debug_assertions);
    let enabled = if supported {
        app.autolaunch().is_enabled().map_err(|error| error.to_string())?
    } else {
        false
    };
    Ok(json!({
        "supported": supported,
        "enabled": enabled,
        "canEnable": can_enable_autostart()?
    }))
}

#[tauri::command]
fn set_autostart_command(
    app: tauri::AppHandle,
    state: State<'_, AgentProcessState>,
    enabled: bool,
) -> Result<Value, String> {
    if cfg!(debug_assertions) {
        return Err("Автозапуск доступен только в собранной версии приложения".to_string());
    }

    let _guard = state.child.lock()
        .map_err(|_| "Не удалось получить блокировку процесса агента".to_string())?;

    if state.exiting.load(Ordering::Acquire) {
        return Err("Приложение завершает работу".to_string());
    }

    if enabled {
        if !can_enable_autostart()? {
            return Err("Сначала войдите в аккаунт с сохранением авторизации и дождитесь подключения к серверу".to_string());
        }
        let exe = env::current_exe()
            .map_err(|error| error.to_string())?;

        let exe_path = exe.to_str()
            .ok_or_else(|| "Некорректный путь к приложению".to_string())?;

        let mut builder = auto_launch::AutoLaunchBuilder::new();

        builder
            .set_app_name("RemoDesk Agent")
            .set_app_path(exe_path)
            .set_args(&["--autostart"])
            .set_windows_enable_mode(
                auto_launch::WindowsEnableMode::CurrentUser
            );

        builder
            .build()
            .and_then(|launcher| launcher.enable())
            .map_err(|error| error.to_string())?;
    } else {
        disable_autostart_if_enabled(&app)?;
    }

    get_autostart_status(app)
}

#[tauri::command]
async fn stop_agent_command(
    app: tauri::AppHandle,
    state: State<'_, AgentProcessState>,
) -> Result<Option<String>, String> {
    stop_agent(&state, true)?;
    Ok(disable_autostart_if_enabled(&app).err().map(|error| {
        format!("Выход выполнен, но не удалось отключить автозапуск: {}", error)
    }))
}

fn stop_agent(state: &AgentProcessState, forget: bool) -> Result<(), String> {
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

    if forget {
        clear_saved_authorization()?;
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

fn show_main_window(app: &tauri::AppHandle) {
    if let Some(window) = app.get_webview_window("main") {
        let _ = window.show();
        let _ = window.unminimize();
        let _ = window.set_focus();
    }
}

#[tauri::command]
async fn show_main_window_command(app: tauri::AppHandle) {
    show_main_window(&app);
}

#[cfg_attr(mobile, tauri::mobile_entry_point)]
pub fn run() {
    tauri::Builder::default()
        .plugin(tauri_plugin_single_instance::init(|app, _args, _cwd| {
            show_main_window(app);
        }))
        .manage(RenameState {
            lock: Mutex::new(()),
        })
        .manage(AgentProcessState::default())
        .plugin(tauri_plugin_opener::init())
        .plugin(tauri_plugin_autostart::Builder::new()
            .app_name("RemoDesk Agent")
            .args(["--autostart"])
            .build())
        .setup(|app| {
            let open_item = MenuItem::with_id(
                app,
                "tray_open",
                "Открыть RemoDesk",
                true,
                None::<&str>,
            )?;

            let quit_item = MenuItem::with_id(
                app,
                "tray_quit",
                "Завершить работу",
                true,
                None::<&str>,
            )?;

            let menu = Menu::with_items(
                app,
                &[&open_item, &quit_item],
            )?;

            let icon = app.default_window_icon()
                .cloned()
                .ok_or_else(|| {
                    std::io::Error::other("Не найдена иконка приложения")
                })?;

            TrayIconBuilder::with_id("remodesk-tray")
                .icon(icon)
                .tooltip("RemoDesk Agent")
                .menu(&menu)
                .show_menu_on_left_click(false)
                .on_menu_event(|app, event| {
                    match event.id.as_ref() {
                        "tray_open" => {
                            show_main_window(app);
                        }
                        "tray_quit" => {
                            let state = app.state::<AgentProcessState>();

                            if !state.exiting.swap(true, Ordering::AcqRel) {
                                app.exit(0);
                            }
                        }
                        _ => {}
                    }
                })
                .on_tray_icon_event(|tray, event| {
                    if let TrayIconEvent::Click {
                        button: MouseButton::Left,
                        button_state: MouseButtonState::Up,
                        ..
                    } = event {
                        show_main_window(tray.app_handle());
                    }
                })
                .build(app)?;

            if !env::args_os().skip(1).any(|arg| arg == "--autostart") {
                show_main_window(app.handle());
            }

            Ok(())
        })
        .on_window_event(|window, event| {
            if window.label() != "main" {
                return;
            }

            let state = window.state::<AgentProcessState>();

            if state.exiting.load(Ordering::Acquire) {
                return;
            }

            if let tauri::WindowEvent::CloseRequested { api, .. } = event {
                api.prevent_close();

                if let Err(error) = window.hide() {
                    eprintln!("Не удалось скрыть окно: {}", error);
                }
            }
        })
        .invoke_handler(tauri::generate_handler![
            get_agent_status,
            login_command,
            restore_session_command,
            show_main_window_command,
            register_command,
            forgot_password_command,
            resend_verification_command,
            stop_agent_command,
            get_autostart_status,
            set_autostart_command,
            rename_pc
        ])
        .build(tauri::generate_context!())
        .expect("error while building tauri application")
        .run(|app_handle, event| {
            if let tauri::RunEvent::Exit = event {
                let state = app_handle.state::<AgentProcessState>();
                state.exiting.store(true, Ordering::Release);

                if let Err(error) = stop_agent(&state, false) {
                    eprintln!("Ошибка остановки Java Agent: {}", error);
                }
            }
        });
}
