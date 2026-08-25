package com.agent.file.service;

import com.agent.exception.AgentProtocolException;
import com.agent.logging.AgentLog;
import com.agent.websocket.AgentMessageTypes;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.java_websocket.client.WebSocketClient;
import org.java_websocket.exceptions.WebsocketNotConnectedException;

import java.util.HashMap;
import java.util.Map;

public class FileProgressService {

    private final WebSocketClient client;
    private final ObjectMapper mapper;

    public FileProgressService(
            WebSocketClient client
    ) {
        this(
                client,
                new ObjectMapper()
        );
    }

    public FileProgressService(
            WebSocketClient client,
            ObjectMapper mapper
    ) {
        if (client == null) {
            throw new IllegalArgumentException(
                    "WebSocketClient не должен быть null"
            );
        }

        if (mapper == null) {
            throw new IllegalArgumentException(
                    "ObjectMapper не должен быть null"
            );
        }

        this.client =
                client;

        this.mapper =
                mapper;
    }

    public void sendFileProgress(
            String pcName,
            String fileId,
            String fileName,
            long downloadedBytes,
            long totalBytes,
            int percent
    ) {
        try {
            Map<String, Object> message =
                    new HashMap<>();

            message.put(
                    "type",
                    AgentMessageTypes.FILE_PROGRESS
            );

            message.put(
                    "pcName",
                    pcName
            );

            message.put(
                    "fileId",
                    fileId
            );

            message.put(
                    "fileName",
                    fileName
            );

            message.put(
                    "downloadedBytes",
                    downloadedBytes
            );

            message.put(
                    "totalBytes",
                    totalBytes
            );

            message.put(
                    "percent",
                    percent
            );

            send(
                    message
            );

        } catch (AgentProtocolException e) {
            AgentLog.error(
                    "Ошибка отправки прогресса файла "
                            + fileName
                            + ": "
                            + safeMessage(e),
                    e
            );
        }
    }

    public void sendFileDownloadComplete(
            String pcName,
            String fileId,
            String fileName
    ) {
        try {
            Map<String, Object> message =
                    new HashMap<>();

            message.put(
                    "type",
                    AgentMessageTypes.FILE_DOWNLOAD_COMPLETE
            );

            message.put(
                    "pcName",
                    pcName
            );

            message.put(
                    "fileId",
                    fileId
            );

            message.put(
                    "fileName",
                    fileName
            );

            send(
                    message
            );

            AgentLog.success(
                    "Серверу отправлено завершение скачивания файла: "
                            + fileName
            );

        } catch (AgentProtocolException e) {
            AgentLog.error(
                    "Ошибка отправки завершения скачивания файла "
                            + fileName
                            + ": "
                            + safeMessage(e),
                    e
            );
        }
    }

    private void send(
            Map<String, Object> message
    ) {
        if (!client.isOpen()) {
            throw new AgentProtocolException(
                    "WebSocket-соединение закрыто, файловое сообщение не отправлено"
            );
        }

        try {
            String json =
                    mapper.writeValueAsString(
                            message
                    );

            client.send(
                    json
            );

        } catch (JsonProcessingException e) {
            throw new AgentProtocolException(
                    "Не удалось преобразовать файловое сообщение в JSON",
                    e
            );

        } catch (WebsocketNotConnectedException e) {
            throw new AgentProtocolException(
                    "WebSocket-соединение было закрыто во время отправки файлового сообщения",
                    e
            );
        }
    }

    private String safeMessage(
            Exception exception
    ) {
        String message =
                exception.getMessage();

        return message == null
                || message.isBlank()
                ? exception.getClass()
                .getSimpleName()
                : message;
    }
}