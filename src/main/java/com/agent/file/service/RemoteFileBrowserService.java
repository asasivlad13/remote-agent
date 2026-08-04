package com.agent.file.service;

import com.agent.file.model.RemoteFileListResult;
import com.agent.logging.AgentLog;
import com.agent.websocket.AgentMessageTypes;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.java_websocket.client.WebSocketClient;

import java.util.HashMap;
import java.util.Map;

public class RemoteFileBrowserService {

    private final WebSocketClient client;
    private final ObjectMapper mapper;
    private final RemoteDirectoryService directoryService;
    private final RemoteFileDownloadService downloadService;

    public RemoteFileBrowserService(
            WebSocketClient client) {

        this(
                client,
                new ObjectMapper(),
                new RemoteDirectoryService(),
                new RemoteFileDownloadService(client)
        );
    }

    public RemoteFileBrowserService(
            WebSocketClient client,
            ObjectMapper mapper,
            RemoteDirectoryService directoryService,
            RemoteFileDownloadService downloadService) {

        this.client = client;
        this.mapper = mapper;
        this.directoryService = directoryService;
        this.downloadService = downloadService;
    }

    public void handleRemoteFileList(
            JsonNode json) {

        String requestId = getText(
                json,
                "requestId",
                ""
        );

        String path = getText(
                json,
                "path",
                ""
        );

        try {
            RemoteFileListResult result =
                    directoryService.list(path);

            Map<String, Object> response =
                    new HashMap<>();

            response.put(
                    "type",
                    AgentMessageTypes.REMOTE_FILE_LIST_RESULT
            );
            response.put(
                    "requestId",
                    requestId
            );
            response.put(
                    "path",
                    result.getPath()
            );
            response.put(
                    "parentPath",
                    result.getParentPath()
            );
            response.put(
                    "items",
                    result.getItems()
            );
            response.put(
                    "truncated",
                    result.isTruncated()
            );
            response.put(
                    "limit",
                    result.getLimit()
            );

            String responseJson =
                    mapper.writeValueAsString(
                            response
                    );

            client.send(responseJson);

            AgentLog.info(
                    "Отправлен список удалённых файлов: "
                            + result.getItems().size()
                            + " элементов, "
                            + responseJson.length()
                            + " символов"
            );

        } catch (Exception e) {
            AgentLog.error(
                    "Ошибка чтения удалённой папки "
                            + path
                            + ": "
                            + safeMessage(e)
            );

            sendRemoteFileError(
                    requestId,
                    "Ошибка чтения папки: "
                            + safeMessage(e)
            );
        }
    }

    public void handleRemoteFileDownload(
            JsonNode json) {

        String requestId = getText(
                json,
                "requestId",
                ""
        );

        String path = getText(
                json,
                "path",
                ""
        );

        AgentLog.info(
                "Получен запрос удалённого скачивания файла: "
                        + path
        );

        downloadService.download(
                requestId,
                path
        );
    }

    private String getText(
            JsonNode json,
            String field,
            String defaultValue) {

        if (json == null
                || !json.has(field)
                || json.get(field).isNull()) {

            return defaultValue;
        }

        return json.get(field)
                .asText(defaultValue);
    }

    private void sendRemoteFileError(
            String requestId,
            String messageText) {

        try {
            Map<String, Object> message =
                    new HashMap<>();

            message.put(
                    "type",
                    AgentMessageTypes.REMOTE_FILE_ERROR
            );
            message.put(
                    "requestId",
                    requestId
            );
            message.put(
                    "message",
                    messageText
            );

            client.send(
                    mapper.writeValueAsString(
                            message
                    )
            );

        } catch (Exception e) {
            AgentLog.error(
                    "Не удалось отправить ошибку удалённого файлового доступа: "
                            + safeMessage(e),
                    e
            );
        }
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