package com.agent.identity;

import com.agent.exception.AgentConfigurationException;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.Optional;
import java.util.UUID;

public final class DeviceCredentialStore {

    private static final String APPLICATION_DIRECTORY =
            "RemotePcAgent";

    private static final String DEVICE_CREDENTIAL_FILE =
            "device.credential";

    private static final int MAX_CREDENTIAL_LENGTH =
            256;

    public Optional<String> load() {
        Path file =
                resolveCredentialFile();

        if (!Files.exists(file)) {
            return Optional.empty();
        }

        try {
            String credential =
                    Files.readString(
                                    file,
                                    StandardCharsets.UTF_8
                            )
                            .strip();

            if (credential.isBlank()) {
                throw new AgentConfigurationException(
                        "Файл device.credential пуст: "
                                + file
                );
            }

            if (credential.length()
                    > MAX_CREDENTIAL_LENGTH) {

                throw new AgentConfigurationException(
                        "Файл device.credential содержит некорректные данные: "
                                + file
                );
            }

            return Optional.of(
                    credential
            );

        } catch (AgentConfigurationException e) {
            throw e;

        } catch (IOException e) {
            throw new AgentConfigurationException(
                    "Не удалось прочитать device credential",
                    e
            );
        }
    }

    public void save(
            String credential
    ) {
        String normalizedCredential =
                normalizeCredential(
                        credential
                );

        Path file =
                resolveCredentialFile();

        Path temporaryFile =
                file.resolveSibling(
                        DEVICE_CREDENTIAL_FILE
                                + ".tmp-"
                                + UUID.randomUUID()
                );

        try {
            Files.createDirectories(
                    file.getParent()
            );

            Files.writeString(
                    temporaryFile,
                    normalizedCredential,
                    StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE_NEW,
                    StandardOpenOption.WRITE
            );

            moveAtomically(
                    temporaryFile,
                    file
            );

        } catch (IOException e) {
            throw new AgentConfigurationException(
                    "Не удалось сохранить device credential",
                    e
            );

        } finally {
            try {
                Files.deleteIfExists(
                        temporaryFile
                );

            } catch (IOException ignored) {
                /*
                 * Основная операция уже завершена или
                 * исключение уже будет обработано выше.
                 */
            }
        }
    }

    public void delete() {
        Path file =
                resolveCredentialFile();

        try {
            Files.deleteIfExists(
                    file
            );

        } catch (IOException e) {
            throw new AgentConfigurationException(
                    "Не удалось удалить device credential",
                    e
            );
        }
    }

    private void moveAtomically(
            Path source,
            Path target
    ) throws IOException {

        try {
            Files.move(
                    source,
                    target,
                    StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING
            );

        } catch (AtomicMoveNotSupportedException e) {
            Files.move(
                    source,
                    target,
                    StandardCopyOption.REPLACE_EXISTING
            );
        }
    }

    private String normalizeCredential(
            String credential
    ) {
        if (credential == null
                || credential.isBlank()) {

            throw new IllegalArgumentException(
                    "Device credential не должен быть пустым"
            );
        }

        String normalized =
                credential.strip();

        if (normalized.length()
                > MAX_CREDENTIAL_LENGTH) {

            throw new IllegalArgumentException(
                    "Device credential имеет недопустимую длину"
            );
        }

        return normalized;
    }

    private Path resolveCredentialFile() {
        String localAppData =
                System.getenv(
                        "LOCALAPPDATA"
                );

        if (localAppData != null
                && !localAppData.isBlank()) {

            return Path.of(
                    localAppData,
                    APPLICATION_DIRECTORY,
                    DEVICE_CREDENTIAL_FILE
            );
        }

        String userHome =
                System.getProperty(
                        "user.home"
                );

        if (userHome == null
                || userHome.isBlank()) {

            throw new AgentConfigurationException(
                    "Не удалось определить каталог для хранения device credential"
            );
        }

        return Path.of(
                userHome,
                ".remote-pc-agent",
                DEVICE_CREDENTIAL_FILE
        );
    }
}