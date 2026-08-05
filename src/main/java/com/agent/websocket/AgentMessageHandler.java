package com.agent.websocket;

import com.agent.control.service.CommandDispatcher;
import com.agent.exception.AgentProtocolException;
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
            JsonNode json = parseMessage(message);

            if (handleStatus(json)) {
                return;
            }

            String type = getRequiredText(
                    json,
                    "type",
                    "Входящее WebSocket-сообщение"
            );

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

        } catch (AgentProtocolException e) {
            AgentLog.error(
                    "Ошибка протокола агента: "
                            + e.getMessage(),
                    e
            );

        } catch (Exception e) {
            AgentLog.error(
                    "Ошибка обработки входящего сообщения: "
                            + safeMessage(e),
                    e
            );
        }
    }

    private JsonNode parseMessage(
            String message) {

        if (message == null
                || message.isBlank()) {

            throw new AgentProtocolException(
                    "Получено пустое WebSocket-сообщение"
            );
        }

        try {
            JsonNode json =
                    mapper.readTree(message);

            if (json == null
                    || !json.isObject()) {

                throw new AgentProtocolException(
                        "WebSocket-сообщение должно содержать JSON-объект"
                );
            }

            return json;

        } catch (AgentProtocolException e) {
            throw e;

        } catch (Exception e) {
            throw new AgentProtocolException(
                    "Получено некорректное JSON-сообщение",
                    e
            );
        }
    }

    private boolean handleStatus(
            JsonNode json) {

        JsonNode statusNode =
                json.get("status");

        if (statusNode == null
                || statusNode.isNull()) {

            return false;
        }

        if (!statusNode.isTextual()) {
            throw new AgentProtocolException(
                    "Поле status должно содержать строку"
            );
        }

        String status =
                statusNode.asText();

        if (status.isBlank()) {
            throw new AgentProtocolException(
                    "Поле status не должно быть пустым"
            );
        }

        AgentLog.success(
                "Статус сервера: " + status
        );

        return true;
    }

    private void handleCommand(
            JsonNode json) throws Exception {

        String action = getRequiredText(
                json,
                "action",
                "Команда агента"
        );

        AgentLog.info(
                "Получена команда: " + action
        );

        commandDispatcher.dispatch(
                action,
                json
        );
    }

    private void handleSettings(
            JsonNode json) {

        String resolution =
                getOptionalText(
                        json,
                        "resolution",
                        "не указано"
                );

        AgentLog.info(
                "Запрошены настройки разрешения: "
                        + resolution
        );
    }

    private String getRequiredText(
            JsonNode json,
            String fieldName,
            String context) {

        JsonNode fieldNode =
                json.get(fieldName);

        if (fieldNode == null
                || fieldNode.isNull()) {

            throw new AgentProtocolException(
                    context
                            + " не содержит обязательное поле "
                            + fieldName
            );
        }

        if (!fieldNode.isTextual()) {
            throw new AgentProtocolException(
                    "Поле "
                            + fieldName
                            + " должно содержать строку"
            );
        }

        String value =
                fieldNode.asText();

        if (value.isBlank()) {
            throw new AgentProtocolException(
                    "Поле "
                            + fieldName
                            + " не должно быть пустым"
            );
        }

        return value;
    }

    private String getOptionalText(
            JsonNode json,
            String fieldName,
            String defaultValue) {

        JsonNode fieldNode =
                json.get(fieldName);

        if (fieldNode == null
                || fieldNode.isNull()) {

            return defaultValue;
        }

        if (!fieldNode.isTextual()) {
            throw new AgentProtocolException(
                    "Поле "
                            + fieldName
                            + " должно содержать строку"
            );
        }

        String value =
                fieldNode.asText();

        return value.isBlank()
                ? defaultValue
                : value;
    }

    private String safeMessage(
            Exception exception) {

        String message =
                exception.getMessage();

        return message == null
                || message.isBlank()
                ? exception.getClass()
                .getSimpleName()
                : message;
    }
}