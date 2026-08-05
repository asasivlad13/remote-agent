package com.agent.file.service;

import com.agent.exception.FileOperationException;
import com.agent.logging.AgentLog;
import com.agent.websocket.AgentMessageTypes;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.java_websocket.client.WebSocketClient;
import org.java_websocket.exceptions.WebsocketNotConnectedException;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;

public class RemoteFileDownloadService {

    private static final int REMOTE_FILE_CHUNK_BYTES =
            12 * 1024;

    private final WebSocketClient client;
    private final ObjectMapper mapper;

    public RemoteFileDownloadService(
            WebSocketClient client) {

        this(
                client,
                new ObjectMapper()
        );
    }

    public RemoteFileDownloadService(
            WebSocketClient client,
            ObjectMapper mapper) {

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

        this.client = client;
        this.mapper = mapper;
    }

    public void download(
            String requestId,
            String path) {

        Thread downloadThread =
                new Thread(
                        () -> executeDownload(
                                requestId,
                                path
                        ),
                        "remote-file-download-"
                                + requestId
                );

        downloadThread.setDaemon(true);
        downloadThread.start();
    }

    private void executeDownload(
            String requestId,
            String path) {

        try {
            File file =
                    validateFile(path);

            String contentType =
                    detectContentType(file);

            AgentLog.info(
                    "Начата отправка удалённого файла: "
                            + file.getAbsolutePath()
            );

            sendDownloadStart(
                    requestId,
                    file,
                    contentType
            );

            sendFileChunks(
                    requestId,
                    file
            );

            sendDownloadComplete(
                    requestId,
                    file
            );

            AgentLog.success(
                    "Удалённый файл отправлен: "
                            + file.getName()
            );

        } catch (FileOperationException e) {
            AgentLog.error(
                    e.getMessage(),
                    e
            );

            sendError(
                    requestId,
                    e.getMessage()
            );

        } catch (Exception e) {
            FileOperationException fileException =
                    new FileOperationException(
                            "Непредвиденная ошибка отправки удалённого файла: "
                                    + path,
                            e
                    );

            AgentLog.error(
                    fileException.getMessage(),
                    fileException
            );

            sendError(
                    requestId,
                    fileException.getMessage()
            );
        }
    }

    private File validateFile(
            String path) {

        if (path == null
                || path.isBlank()) {

            throw new FileOperationException(
                    "Путь к файлу не указан"
            );
        }

        File file =
                new File(path);

        if (!file.exists()) {
            throw new FileOperationException(
                    "Файл не найден: "
                            + path
            );
        }

        if (!file.isFile()) {
            throw new FileOperationException(
                    "Выбранный путь не является файлом: "
                            + path
            );
        }

        if (!file.canRead()) {
            throw new FileOperationException(
                    "Нет доступа к файлу: "
                            + path
            );
        }

        return file;
    }

    private String detectContentType(
            File file) {

        try {
            String contentType =
                    Files.probeContentType(
                            Path.of(
                                    file.getAbsolutePath()
                            )
                    );

            if (contentType != null
                    && !contentType.isBlank()) {

                return contentType;
            }

        } catch (IOException e) {
            AgentLog.warn(
                    "Не удалось определить тип файла "
                            + file.getName()
                            + ": "
                            + safeMessage(e)
            );
        }

        return "application/octet-stream";
    }

    private void sendDownloadStart(
            String requestId,
            File file,
            String contentType) {

        Map<String, Object> message =
                new HashMap<>();

        message.put(
                "type",
                AgentMessageTypes.REMOTE_FILE_DOWNLOAD_START
        );
        message.put(
                "requestId",
                requestId
        );
        message.put(
                "fileName",
                file.getName()
        );
        message.put(
                "path",
                file.getAbsolutePath()
        );
        message.put(
                "size",
                file.length()
        );
        message.put(
                "contentType",
                contentType
        );

        try {
            send(message);

        } catch (FileOperationException e) {
            throw new FileOperationException(
                    "Не удалось отправить начало скачивания файла "
                            + file.getName(),
                    e
            );
        }
    }

    private void sendFileChunks(
            String requestId,
            File file) {

        byte[] buffer =
                new byte[REMOTE_FILE_CHUNK_BYTES];

        long fileSize =
                file.length();

        long sentBytes = 0;
        int sequence = 0;

        try (FileInputStream inputStream =
                     new FileInputStream(file)) {

            int read;

            while ((read =
                    inputStream.read(buffer)) != -1) {

                byte[] part =
                        read == buffer.length
                                ? buffer
                                : Arrays.copyOf(
                                buffer,
                                read
                        );

                sentBytes += read;

                Map<String, Object> message =
                        new HashMap<>();

                message.put(
                        "type",
                        AgentMessageTypes.REMOTE_FILE_DOWNLOAD_CHUNK
                );
                message.put(
                        "requestId",
                        requestId
                );
                message.put(
                        "seq",
                        sequence++
                );
                message.put(
                        "chunk",
                        Base64.getEncoder()
                                .encodeToString(part)
                );
                message.put(
                        "sentBytes",
                        sentBytes
                );
                message.put(
                        "totalBytes",
                        fileSize
                );
                message.put(
                        "percent",
                        calculatePercent(
                                sentBytes,
                                fileSize
                        )
                );

                send(message);
            }

        } catch (FileOperationException e) {
            throw e;

        } catch (IOException e) {
            throw new FileOperationException(
                    "Не удалось прочитать содержимое файла "
                            + file.getName(),
                    e
            );
        }
    }

    private void sendDownloadComplete(
            String requestId,
            File file) {

        Map<String, Object> message =
                new HashMap<>();

        message.put(
                "type",
                AgentMessageTypes.REMOTE_FILE_DOWNLOAD_COMPLETE
        );
        message.put(
                "requestId",
                requestId
        );
        message.put(
                "fileName",
                file.getName()
        );
        message.put(
                "size",
                file.length()
        );

        try {
            send(message);

        } catch (FileOperationException e) {
            throw new FileOperationException(
                    "Не удалось отправить завершение скачивания файла "
                            + file.getName(),
                    e
            );
        }
    }

    private void sendError(
            String requestId,
            String messageText) {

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

        try {
            send(message);

        } catch (FileOperationException e) {
            AgentLog.error(
                    "Не удалось отправить ошибку скачивания удалённого файла: "
                            + safeMessage(e),
                    e
            );
        }
    }

    private void send(
            Map<String, Object> message) {

        if (!client.isOpen()) {
            throw new FileOperationException(
                    "WebSocket-соединение закрыто"
            );
        }

        try {
            String json =
                    mapper.writeValueAsString(
                            message
                    );

            client.send(json);

        } catch (JsonProcessingException e) {
            throw new FileOperationException(
                    "Не удалось преобразовать сообщение удалённого файла в JSON",
                    e
            );

        } catch (WebsocketNotConnectedException e) {
            throw new FileOperationException(
                    "WebSocket-соединение было закрыто во время отправки файла",
                    e
            );
        }
    }

    private int calculatePercent(
            long sentBytes,
            long totalBytes) {

        if (totalBytes <= 0) {
            return 100;
        }

        return (int) Math.min(
                100,
                sentBytes * 100 / totalBytes
        );
    }

    private String safeMessage(
            Exception exception) {

        String message =
                exception.getMessage();

        return message == null
                || message.isBlank()
                ? exception.getClass().getSimpleName()
                : message;
    }
}