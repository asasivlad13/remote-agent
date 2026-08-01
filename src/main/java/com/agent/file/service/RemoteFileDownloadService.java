package com.agent.file.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.java_websocket.client.WebSocketClient;

import java.io.File;
import java.io.FileInputStream;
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

    public RemoteFileDownloadService(WebSocketClient client) {
        this(
                client,
                new ObjectMapper()
        );
    }

    public RemoteFileDownloadService(WebSocketClient client,
                                     ObjectMapper mapper) {
        this.client = client;
        this.mapper = mapper;
    }

    public void download(String requestId,
                         String path) {
        Thread downloadThread = new Thread(() -> {
            try {
                File file = validateFile(path);
                String contentType = detectContentType(file);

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

            } catch (Exception e) {
                sendError(
                        requestId,
                        "Ошибка скачивания файла: "
                                + e.getMessage()
                );
            }
        }, "remote-file-download-" + requestId);

        downloadThread.start();
    }

    private File validateFile(String path) {
        if (path == null || path.isBlank()) {
            throw new IllegalArgumentException(
                    "Путь к файлу не указан"
            );
        }

        File file = new File(path);

        if (!file.exists()) {
            throw new IllegalArgumentException(
                    "Файл не найден: " + path
            );
        }

        if (!file.isFile()) {
            throw new IllegalArgumentException(
                    "Выбранный путь не является файлом: "
                            + path
            );
        }

        if (!file.canRead()) {
            throw new IllegalArgumentException(
                    "Нет доступа к файлу: " + path
            );
        }

        return file;
    }

    private String detectContentType(File file) {
        try {
            String contentType = Files.probeContentType(
                    Path.of(file.getAbsolutePath())
            );

            if (contentType != null
                    && !contentType.isBlank()) {
                return contentType;
            }

        } catch (Exception ignored) {
        }

        return "application/octet-stream";
    }

    private void sendDownloadStart(String requestId,
                                   File file,
                                   String contentType)
            throws Exception {
        Map<String, Object> message = new HashMap<>();

        message.put(
                "type",
                "REMOTE_FILE_DOWNLOAD_START"
        );
        message.put("requestId", requestId);
        message.put("fileName", file.getName());
        message.put("path", file.getAbsolutePath());
        message.put("size", file.length());
        message.put("contentType", contentType);

        send(message);
    }

    private void sendFileChunks(String requestId,
                                File file)
            throws Exception {
        byte[] buffer =
                new byte[REMOTE_FILE_CHUNK_BYTES];

        long fileSize = file.length();
        long sentBytes = 0;
        int sequence = 0;

        try (FileInputStream inputStream =
                     new FileInputStream(file)) {
            int read;

            while ((read = inputStream.read(buffer)) != -1) {
                byte[] part = read == buffer.length
                        ? buffer
                        : Arrays.copyOf(buffer, read);

                sentBytes += read;

                Map<String, Object> message =
                        new HashMap<>();

                message.put(
                        "type",
                        "REMOTE_FILE_DOWNLOAD_CHUNK"
                );
                message.put("requestId", requestId);
                message.put("seq", sequence++);
                message.put(
                        "chunk",
                        Base64.getEncoder()
                                .encodeToString(part)
                );
                message.put("sentBytes", sentBytes);
                message.put("totalBytes", fileSize);
                message.put(
                        "percent",
                        calculatePercent(
                                sentBytes,
                                fileSize
                        )
                );

                send(message);
            }
        }
    }

    private void sendDownloadComplete(String requestId,
                                      File file)
            throws Exception {
        Map<String, Object> message =
                new HashMap<>();

        message.put(
                "type",
                "REMOTE_FILE_DOWNLOAD_COMPLETE"
        );
        message.put("requestId", requestId);
        message.put("fileName", file.getName());
        message.put("size", file.length());

        send(message);
    }

    private void sendError(String requestId,
                           String messageText) {
        try {
            Map<String, Object> message =
                    new HashMap<>();

            message.put(
                    "type",
                    "REMOTE_FILE_ERROR"
            );
            message.put("requestId", requestId);
            message.put("message", messageText);

            send(message);

        } catch (Exception e) {
            System.err.println(
                    "Remote file error send failed: "
                            + e.getMessage()
            );
        }
    }

    private void send(Map<String, Object> message)
            throws Exception {
        client.send(
                mapper.writeValueAsString(message)
        );
    }

    private int calculatePercent(long sentBytes,
                                 long totalBytes) {
        if (totalBytes <= 0) {
            return 100;
        }

        return (int) Math.min(
                100,
                sentBytes * 100 / totalBytes
        );
    }
}