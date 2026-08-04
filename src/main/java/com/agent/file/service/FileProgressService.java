package com.agent.file.service;

import com.agent.logging.AgentLog;
import com.agent.websocket.AgentMessageTypes;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.java_websocket.client.WebSocketClient;

import java.util.HashMap;
import java.util.Map;

public class FileProgressService {

    private final WebSocketClient client;
    private final ObjectMapper mapper;

    public FileProgressService(
            WebSocketClient client) {

        this(
                client,
                new ObjectMapper()
        );
    }

    public FileProgressService(
            WebSocketClient client,
            ObjectMapper mapper) {

        this.client = client;
        this.mapper = mapper;
    }

    public void sendFileProgress(
            String pcName,
            String macAddress,
            String fileId,
            String fileName,
            long downloadedBytes,
            long totalBytes,
            int percent) {

        try {
            Map<String, Object> message =
                    new HashMap<>();

            message.put(
                    "type",
                    AgentMessageTypes.FILE_PROGRESS
            );
            message.put("pcName", pcName);
            message.put("mac", macAddress);
            message.put("fileId", fileId);
            message.put("fileName", fileName);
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

            send(message);

        } catch (Exception e) {
            AgentLog.error(
                    "Ошибка отправки прогресса файла "
                            + fileName
                            + ": "
                            + safeMessage(e)
            );
        }
    }

    public void sendFileDownloadComplete(
            String pcName,
            String macAddress,
            String fileId,
            String fileName) {

        try {
            Map<String, Object> message =
                    new HashMap<>();

            message.put(
                    "type",
                    AgentMessageTypes.FILE_DOWNLOAD_COMPLETE
            );
            message.put("pcName", pcName);
            message.put("mac", macAddress);
            message.put("fileId", fileId);
            message.put("fileName", fileName);

            send(message);

            AgentLog.success(
                    "Серверу отправлено завершение скачивания файла: "
                            + fileName
            );

        } catch (Exception e) {
            AgentLog.error(
                    "Ошибка отправки завершения скачивания файла "
                            + fileName
                            + ": "
                            + safeMessage(e)
            );
        }
    }

    private void send(
            Map<String, Object> message)
            throws Exception {

        client.send(
                mapper.writeValueAsString(
                        message
                )
        );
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