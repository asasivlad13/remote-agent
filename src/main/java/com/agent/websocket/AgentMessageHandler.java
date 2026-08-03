package com.agent.websocket;

import com.agent.control.service.CommandDispatcher;
import com.agent.file.service.RemoteFileBrowserService;
import com.agent.logging.AgentLog;
import com.agent.ui.service.NotificationService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

public class AgentMessageHandler {

    private final ObjectMapper mapper;
    private final CommandDispatcher commandDispatcher;
    private final RemoteFileBrowserService remoteFileBrowserService;
    private final NotificationService notificationService;

    public AgentMessageHandler(
            CommandDispatcher commandDispatcher,
            RemoteFileBrowserService remoteFileBrowserService,
            NotificationService notificationService) {

        this(
                new ObjectMapper(),
                commandDispatcher,
                remoteFileBrowserService,
                notificationService
        );
    }

    public AgentMessageHandler(
            ObjectMapper mapper,
            CommandDispatcher commandDispatcher,
            RemoteFileBrowserService remoteFileBrowserService,
            NotificationService notificationService) {

        this.mapper = mapper;
        this.commandDispatcher = commandDispatcher;
        this.remoteFileBrowserService =
                remoteFileBrowserService;
        this.notificationService =
                notificationService;
    }

    public void handle(String message) {
        AgentLog.received(message);

        try {
            JsonNode json = mapper.readTree(message);

            if (handleStatus(json)) {
                return;
            }

            if (!json.has("type")
                    || json.get("type").isNull()) {

                AgentLog.warn(
                        "Входящее сообщение не содержит поле type"
                );
                return;
            }

            String type = json.get("type").asText();

            switch (type) {
                case AgentMessageTypes.REMOTE_FILE_LIST:
                    remoteFileBrowserService
                            .handleRemoteFileList(json);
                    break;

                case AgentMessageTypes.REMOTE_FILE_DOWNLOAD:
                    remoteFileBrowserService
                            .handleRemoteFileDownload(json);
                    break;

                case AgentMessageTypes.COMMAND:
                    handleCommand(json);
                    break;

                case AgentMessageTypes.SETTINGS:
                    handleSettings(json);
                    break;

                case AgentMessageTypes.NOTIFICATION:
                    notificationService
                            .handleNotification(json);
                    break;

                default:
                    AgentLog.warn(
                            "Неизвестный тип WebSocket-сообщения: "
                                    + type
                    );
                    break;
            }

        } catch (Exception e) {
            AgentLog.error(
                    "Ошибка обработки входящего сообщения: "
                            + safeMessage(e),
                    e
            );
        }
    }

    private boolean handleStatus(JsonNode json) {
        if (!json.has("status")
                || json.get("status").isNull()) {
            return false;
        }

        String status = json.get("status").asText();

        AgentLog.success(
                "Статус сервера: " + status
        );

        return true;
    }

    private void handleCommand(JsonNode json)
            throws Exception {

        if (!json.has("action")
                || json.get("action").isNull()) {

            AgentLog.warn(
                    "Команда не содержит поле action"
            );
            return;
        }

        String action = json.get("action").asText();

        AgentLog.info(
                "Получена команда: " + action
        );

        commandDispatcher.dispatch(
                action,
                json
        );
    }

    private void handleSettings(JsonNode json) {
        String resolution =
                json.has("resolution")
                        && !json.get("resolution").isNull()
                        ? json.get("resolution").asText()
                        : "не указано";

        AgentLog.info(
                "Запрошены настройки разрешения: "
                        + resolution
        );
    }

    private String safeMessage(Exception exception) {
        String message = exception.getMessage();

        return message == null || message.isBlank()
                ? exception.getClass().getSimpleName()
                : message;
    }
}