package com.agent.identity;

import com.agent.exception.AgentAuthenticationException;
import com.agent.logging.AgentLog;
import com.sun.jna.platform.win32.Crypt32Util;
import com.sun.jna.platform.win32.WinCrypt;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;
import java.util.Optional;
import java.util.UUID;

public final class DeviceCredentialStore {

    private static final int MAX_CREDENTIAL_LENGTH = 256;
    private static final int MAX_ENCRYPTED_LENGTH = 16_384;

    private final Path credentialPath;
    private final boolean remember;
    private final byte[] entropy;
    private volatile String credential;

    public DeviceCredentialStore(
            UUID installationId,
            String apiUrl,
            String wsUrl,
            String email,
            boolean remember
    ) {
        String localAppData = System.getenv("LOCALAPPDATA");
        if (localAppData == null || localAppData.isBlank()) {
            throw new AgentAuthenticationException(
                    "Не удалось определить каталог LOCALAPPDATA"
            );
        }
        this.credentialPath = Path.of(localAppData, "RemotePcAgent", "device.credential.dpapi");
        this.remember = remember;
        this.entropy = String.join("\n", "RemoDesk.DeviceCredential.v1",
                installationId.toString(), apiUrl, wsUrl, email)
                .getBytes(StandardCharsets.UTF_8);
    }

    public Optional<String> load() {
        return Optional.ofNullable(credential);
    }

    public String restore() {
        byte[] plain = null;
        try (InputStream input = Files.newInputStream(credentialPath)) {
            byte[] encrypted = input.readNBytes(MAX_ENCRYPTED_LENGTH + 1);
            if (encrypted.length == 0 || encrypted.length > MAX_ENCRYPTED_LENGTH) {
                throw new IOException("Некорректный размер хранилища");
            }
            plain = Crypt32Util.cryptUnprotectData(
                    encrypted, entropy, WinCrypt.CRYPTPROTECT_UI_FORBIDDEN, null
            );
            credential = normalize(new String(plain, StandardCharsets.UTF_8));
            return credential;
        } catch (IOException | RuntimeException ex) {
            throw new AgentAuthenticationException(
                    "Не удалось восстановить сохранённую авторизацию. Войдите в аккаунт повторно"
            );
        } finally {
            if (plain != null) {
                Arrays.fill(plain, (byte) 0);
            }
        }
    }

    public void save(String value) {
        String normalized = normalize(value);
        credential = normalized;

        if (!remember) {
            AgentLog.success("Device credential сохранён в памяти агента");
            return;
        }

        byte[] plain = normalized.getBytes(StandardCharsets.UTF_8);
        Path temp = null;
        try {
            byte[] encrypted = Crypt32Util.cryptProtectData(
                    plain, entropy, WinCrypt.CRYPTPROTECT_UI_FORBIDDEN,
                    "RemoDesk Device Credential", null
            );
            if (encrypted.length == 0 || encrypted.length > MAX_ENCRYPTED_LENGTH) {
                throw new IOException("Некорректный размер хранилища");
            }
            Files.createDirectories(credentialPath.getParent());
            temp = Files.createTempFile(credentialPath.getParent(), "device-", ".dpapi.tmp");
            Files.write(temp, encrypted);
            try {
                Files.move(temp, credentialPath, StandardCopyOption.ATOMIC_MOVE,
                        StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException ex) {
                Files.move(temp, credentialPath, StandardCopyOption.REPLACE_EXISTING);
            }
            AgentLog.success("Device credential сохранён с защитой Windows DPAPI");
        } catch (IOException | RuntimeException ex) {
            AgentLog.warn("Не удалось сохранить авторизацию. Она доступна только в текущем сеансе");
        } finally {
            Arrays.fill(plain, (byte) 0);
            if (temp != null) {
                try {
                    Files.deleteIfExists(temp);
                } catch (IOException ex) {
                    AgentLog.warn("Не удалось удалить временный зашифрованный файл");
                }
            }
        }
    }

    public void clearSaved() {
        try {
            Files.deleteIfExists(credentialPath);
        } catch (IOException ex) {
            throw new AgentAuthenticationException("Не удалось удалить сохранённую авторизацию");
        }
    }

    public void forget() {
        credential = null;
        try {
            clearSaved();
        } catch (RuntimeException ex) {
            AgentLog.warn("Не удалось удалить сохранённую авторизацию");
        }
    }

    private String normalize(String value) {
        if (value == null || value.isBlank() || value.strip().length() > MAX_CREDENTIAL_LENGTH) {
            throw new IllegalArgumentException("Некорректный device credential");
        }
        return value.strip();
    }
}
