package com.agent.file.service;

import com.agent.file.model.RemoteFileListResult;
import com.fasterxml.jackson.databind.JsonNode;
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

public class RemoteFileBrowserService {

    private static final int REMOTE_FILE_CHUNK_BYTES =
            12 * 1024;

    private final WebSocketClient client;
    private final ObjectMapper mapper;
    private final RemoteDirectoryService directoryService;

    public RemoteFileBrowserService(WebSocketClient client) {
        this(
                client,
                new ObjectMapper(),
                new RemoteDirectoryService()
        );
    }

    public RemoteFileBrowserService(
            WebSocketClient client,
            ObjectMapper mapper,
            RemoteDirectoryService directoryService) {
        this.client = client;
        this.mapper = mapper;
        this.directoryService = directoryService;
    }

    public void handleRemoteFileList(JsonNode json) {
        String requestId = json.has("requestId")
                ? json.get("requestId").asText()
                : "";

        String path = json.has("path")
                && !json.get("path").isNull()
                ? json.get("path").asText()
                : "";

        try {
            RemoteFileListResult result =
                    directoryService.list(path);

            Map<String, Object> response = new HashMap<>();

            response.put(
                    "type",
                    "REMOTE_FILE_LIST_RESULT"
            );
            response.put("requestId", requestId);
            response.put("path", result.getPath());
            response.put(
                    "parentPath",
                    result.getParentPath()
            );
            response.put("items", result.getItems());
            response.put(
                    "truncated",
                    result.isTruncated()
            );
            response.put("limit", result.getLimit());

            String responseJson =
                    mapper.writeValueAsString(response);

            System.out.println(
                    "→ Remote file list result: "
                            + result.getItems().size()
                            + " items, "
                            + responseJson.length()
                            + " chars"
            );

            client.send(responseJson);

        } catch (Exception e) {
            sendRemoteFileError(
                    requestId,
                    "Ошибка чтения папки: "
                            + e.getMessage()
            );
        }
    }

    public void handleRemoteFileDownload(JsonNode json) {
        String requestId = json.has("requestId")
                ? json.get("requestId").asText()
                : "";

        String path = json.has("path")
                ? json.get("path").asText()
                : "";

        Thread downloadThread = new Thread(() -> {
            try {
                File file = new File(path);

                validateDownloadFile(
                        requestId,
                        file,
                        path
                );

                String contentType =
                        detectContentType(file);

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
                sendRemoteFileError(
                        requestId,
                        "Ошибка скачивания файла: "
                                + e.getMessage()
                );
            }
        }, "remote-file-download-" + requestId);

        downloadThread.start();
    }

    private void validateDownloadFile(String requestId,
                                      File file,
                                      String path) {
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
        Map<String, Object> start = new HashMap<>();

        start.put(
                "type",
                "REMOTE_FILE_DOWNLOAD_START"
        );
        start.put("requestId", requestId);
        start.put("fileName", file.getName());
        start.put("path", file.getAbsolutePath());
        start.put("size", file.length());
        start.put("contentType", contentType);

        client.send(
                mapper.writeValueAsString(start)
        );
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

                Map<String, Object> chunk =
                        new HashMap<>();

                chunk.put(
                        "type",
                        "REMOTE_FILE_DOWNLOAD_CHUNK"
                );
                chunk.put("requestId", requestId);
                chunk.put("seq", sequence++);
                chunk.put(
                        "chunk",
                        Base64.getEncoder()
                                .encodeToString(part)
                );
                chunk.put("sentBytes", sentBytes);
                chunk.put("totalBytes", fileSize);
                chunk.put(
                        "percent",
                        calculatePercent(
                                sentBytes,
                                fileSize
                        )
                );

                client.send(
                        mapper.writeValueAsString(chunk)
                );
            }
        }
    }

    private void sendDownloadComplete(String requestId,
                                      File file)
            throws Exception {
        Map<String, Object> complete =
                new HashMap<>();

        complete.put(
                "type",
                "REMOTE_FILE_DOWNLOAD_COMPLETE"
        );
        complete.put("requestId", requestId);
        complete.put("fileName", file.getName());
        complete.put("size", file.length());

        client.send(
                mapper.writeValueAsString(complete)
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

    private void sendRemoteFileError(String requestId,
                                     String message) {
        try {
            Map<String, Object> error =
                    new HashMap<>();

            error.put("type", "REMOTE_FILE_ERROR");
            error.put("requestId", requestId);
            error.put("message", message);

            client.send(
                    mapper.writeValueAsString(error)
            );

        } catch (Exception e) {
            System.err.println(
                    "Remote file error send failed: "
                            + e.getMessage()
            );
        }
    }
}