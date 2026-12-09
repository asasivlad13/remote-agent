use reqwest::Url;
use serde::Deserialize;
use serde_json::Value;
use std::fs;
use std::net::IpAddr;
use std::path::Path;

pub(super) const DEFAULT_BACKEND_URL: &str = "http://127.0.0.1:8080";

#[derive(Deserialize)]
#[serde(rename_all = "camelCase", deny_unknown_fields)]
struct ServerConfig {
    backend_url: String,
}

pub(super) fn load() -> Result<String, String> {
    load_from(&super::saved_authorization_directory()?.join("server.json"))
}

fn load_from(path: &Path) -> Result<String, String> {
    match fs::read_to_string(path) {
        Ok(contents) => parse_config(&contents),
        Err(error) if error.kind() == std::io::ErrorKind::NotFound => {
            Ok(DEFAULT_BACKEND_URL.to_string())
        }
        Err(error) => Err(format!("Не удалось прочитать server.json: {}", error)),
    }
}

fn parse_config(contents: &str) -> Result<String, String> {
    let config: ServerConfig = serde_json::from_str(contents.trim_start_matches('\u{feff}'))
        .map_err(|_| "Некорректный файл server.json".to_string())?;

    normalize(&config.backend_url)
}

fn normalize(value: &str) -> Result<String, String> {
    let value = value.trim();

    if !(value.starts_with("http://") || value.starts_with("https://"))
        || value.chars().any(|c| c.is_whitespace() || c.is_control())
        || value.contains(['\\', '@', '?', '#'])
    {
        return Err("Укажите корректный адрес HTTP или HTTPS".to_string());
    }

    let authority = value.split_once("://")
        .map(|(_, rest)| rest.trim_end_matches('/'))
        .ok_or_else(|| "Некорректный адрес сервера".to_string())?;

    if authority.is_empty() || authority.contains('/') {
        return Err("Адрес сервера должен содержать только схему, хост и порт".to_string());
    }

    let url = Url::parse(value)
        .map_err(|_| "Некорректный адрес сервера".to_string())?;

    if url.path() != "/" || url.port() == Some(0) {
        return Err("Адрес сервера должен содержать только схему, хост и порт".to_string());
    }

    let host = url.host_str()
        .ok_or_else(|| "Не указан хост сервера".to_string())?;

    let ip = host.trim_matches(['[', ']']).parse::<IpAddr>();
    if ip.is_err() && !host.trim_end_matches('.').split('.').all(|label| {
        !label.is_empty()
            && !label.starts_with('-')
            && !label.ends_with('-')
            && label.bytes().all(|c| c.is_ascii_alphanumeric() || c == b'-')
    }) {
        return Err("Некорректное доменное имя сервера".to_string());
    }

    if url.scheme() == "http" {
        let local = host == "localhost" || match ip {
            Ok(IpAddr::V4(address)) => address.is_loopback() || address.is_private(),
            Ok(IpAddr::V6(address)) => address.is_loopback() || address.is_unique_local(),
            Err(_) => false,
        };

        if !local {
            return Err("Для нелокального сервера требуется HTTPS".to_string());
        }
    }

    Ok(url.origin().ascii_serialization())
}

pub(super) fn matches_remembered(data: &Value, backend_url: &str) -> bool {
    match data.get("backendUrl") {
        None => backend_url == DEFAULT_BACKEND_URL,
        Some(value) => value.as_str() == Some(backend_url),
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use serde_json::json;

    #[test]
    fn normalizes_supported_server_addresses() {
        for (input, expected) in [
            ("http://127.0.0.1:8080/", DEFAULT_BACKEND_URL),
            ("http://192.168.50.22:8080", "http://192.168.50.22:8080"),
            ("http://localhost:8080", "http://localhost:8080"),
            ("http://[::1]:8080", "http://[::1]:8080"),
            ("https://API.Remodesk.example:443/", "https://api.remodesk.example"),
            ("https://203.0.113.10:8443", "https://203.0.113.10:8443"),
        ] {
            assert_eq!(normalize(input).unwrap(), expected);
        }
    }

    #[test]
    fn rejects_invalid_and_insecure_server_addresses() {
        for input in [
            "",
            "ftp://api.remodesk.example",
            "http://api.remodesk.example",
            "http://203.0.113.10:8080",
            "https://user:password@api.remodesk.example",
            "https://api.remodesk.example/auth",
            "https://api.remodesk.example?token=1",
            "https://api.remodesk.example#fragment",
            "https://api.remodesk.example:0",
            "https://foo_bar.example",
        ] {
            assert!(normalize(input).is_err(), "Unexpected address: {input}");
        }
    }

    #[test]
    fn reads_valid_json_and_rejects_invalid_configuration() {
        assert_eq!(
            parse_config(r#"{"backendUrl":"http://192.168.50.22:8080"}"#).unwrap(),
            "http://192.168.50.22:8080"
        );
        assert!(parse_config("{}").is_err());
        assert!(parse_config(r#"{"backendUrl":123}"#).is_err());
        assert!(parse_config(r#"{"backendUrl":"http://127.0.0.1:8080","wsUrl":"ws://other"}"#).is_err());
    }

    #[test]
    fn prevents_restoring_credentials_for_another_server() {
        let legacy = json!({"email": "test@example.test"});
        assert!(matches_remembered(&legacy, DEFAULT_BACKEND_URL));
        assert!(!matches_remembered(&legacy, "http://192.168.50.22:8080"));

        let saved = json!({"backendUrl": "https://api.remodesk.example"});
        assert!(matches_remembered(&saved, "https://api.remodesk.example"));
        assert!(!matches_remembered(&saved, DEFAULT_BACKEND_URL));
        assert!(!matches_remembered(&saved, "https://other.example"));
        assert!(!matches_remembered(&json!({"backendUrl": null}), DEFAULT_BACKEND_URL));
    }
}
