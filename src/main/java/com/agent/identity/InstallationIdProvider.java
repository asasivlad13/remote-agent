package com.agent.identity;

import com.agent.exception.AgentConfigurationException;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.UUID;

public final class InstallationIdProvider {

    private static final String APPLICATION_DIRECTORY =
            "RemotePcAgent";

    private static final String INSTALLATION_ID_FILE =
            "installation.id";

    private InstallationIdProvider() {
    }

    public static UUID getInstallationId() {
        Path file = resolveInstallationIdFile();

        try {
            Files.createDirectories(file.getParent());

            if (Files.exists(file)) {
                return readInstallationId(file);
            }

            UUID installationId = UUID.randomUUID();

            try {
                Files.writeString(
                        file,
                        installationId.toString(),
                        StandardCharsets.UTF_8,
                        StandardOpenOption.CREATE_NEW,
                        StandardOpenOption.WRITE
                );

                return installationId;

            } catch (FileAlreadyExistsException e) {
                /*
                 * Другой экземпляр агента мог создать файл
                 * между проверкой exists() и записью.
                 */
                return readInstallationId(file);
            }

        } catch (AgentConfigurationException e) {
            throw e;

        } catch (IOException e) {
            throw new AgentConfigurationException(
                    "Не удалось получить постоянный идентификатор установки агента",
                    e
            );
        }
    }

    private static UUID readInstallationId(
            Path file
    ) throws IOException {

        String value =
                Files.readString(
                                file,
                                StandardCharsets.UTF_8
                        )
                        .trim();

        if (value.isBlank()) {
            throw new AgentConfigurationException(
                    "Файл installation.id пуст: " + file
            );
        }

        try {
            return UUID.fromString(value);

        } catch (IllegalArgumentException e) {
            throw new AgentConfigurationException(
                    "Файл installation.id содержит некорректный UUID: "
                            + file,
                    e
            );
        }
    }

    private static Path resolveInstallationIdFile() {
        String localAppData =
                System.getenv("LOCALAPPDATA");

        if (localAppData != null
                && !localAppData.isBlank()) {

            return Path.of(
                    localAppData,
                    APPLICATION_DIRECTORY,
                    INSTALLATION_ID_FILE
            );
        }

        String userHome =
                System.getProperty("user.home");

        if (userHome == null
                || userHome.isBlank()) {

            throw new AgentConfigurationException(
                    "Не удалось определить каталог для хранения installation.id"
            );
        }

        return Path.of(
                userHome,
                ".remote-pc-agent",
                INSTALLATION_ID_FILE
        );
    }
}