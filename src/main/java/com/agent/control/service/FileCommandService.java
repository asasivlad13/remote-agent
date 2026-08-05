package com.agent.control.service;

import com.agent.exception.AgentProtocolException;
import com.agent.file.listener.FileDownloadProgressListener;
import com.agent.file.service.FileDownloadManager;
import com.agent.file.service.FileTransferManager;
import com.agent.logging.AgentLog;
import com.fasterxml.jackson.databind.JsonNode;

public class FileCommandService {

    private final FileTransferManager fileTransferManager;
    private final FileDownloadManager fileDownloadManager;
    private final FileProgressSender progressSender;

    public FileCommandService(
            FileTransferManager fileTransferManager,
            FileDownloadManager fileDownloadManager,
            FileProgressSender progressSender) {

        this.fileTransferManager = fileTransferManager;
        this.fileDownloadManager = fileDownloadManager;
        this.progressSender = progressSender;
    }

    public void handleFileStart(
            JsonNode json) {

        String transferId = getRequiredText(
                json,
                "transferId",
                "FILE_START"
        );

        String fileName = getRequiredText(
                json,
                "fileName",
                "FILE_START"
        );

        long fileSize = getRequiredLong(
                json,
                "fileSize",
                "FILE_START"
        );

        if (fileSize < 0) {
            throw new AgentProtocolException(
                    "Команда FILE_START содержит отрицательный fileSize"
            );
        }

        fileTransferManager.startTransfer(
                transferId,
                fileName,
                fileSize
        );
    }

    public void handleFileChunk(
            JsonNode json) {

        fileTransferManager.receiveChunk(
                getRequiredText(
                        json,
                        "transferId",
                        "FILE_CHUNK"
                ),
                getRequiredText(
                        json,
                        "chunk",
                        "FILE_CHUNK"
                )
        );
    }

    public void handleFileEnd(
            JsonNode json) {

        fileTransferManager.finishTransfer(
                getRequiredText(
                        json,
                        "transferId",
                        "FILE_END"
                )
        );
    }

    public void handleFileDownload(
            JsonNode json) {

        String fileId = getRequiredText(
                json,
                "fileId",
                "FILE_DOWNLOAD"
        );

        String fileName = getRequiredText(
                json,
                "fileName",
                "FILE_DOWNLOAD"
        );

        String downloadUrl = getRequiredText(
                json,
                "downloadUrl",
                "FILE_DOWNLOAD"
        );

        String encryptionKey = getRequiredText(
                json,
                "encryptionKey",
                "FILE_DOWNLOAD"
        );

        String iv = getRequiredText(
                json,
                "iv",
                "FILE_DOWNLOAD"
        );

        Thread downloadThread = new Thread(
                () -> downloadFile(
                        fileId,
                        fileName,
                        downloadUrl,
                        encryptionKey,
                        iv
                ),
                "file-download-" + fileId
        );

        downloadThread.setDaemon(true);
        downloadThread.start();
    }

    public void handleFilePause(
            JsonNode json) {

        fileDownloadManager.pauseDownload(
                getRequiredText(
                        json,
                        "fileId",
                        "FILE_PAUSE"
                )
        );
    }

    public void handleFileResume(
            JsonNode json) {

        fileDownloadManager.resumeDownload(
                getRequiredText(
                        json,
                        "fileId",
                        "FILE_RESUME"
                )
        );
    }

    public void handleFileCancel(
            JsonNode json) {

        String fileId =
                getOptionalText(
                        json,
                        "fileId"
                );

        if (fileId != null) {
            fileDownloadManager.cancelDownload(
                    fileId
            );
            return;
        }

        String transferId =
                getOptionalText(
                        json,
                        "transferId"
                );

        if (transferId != null) {
            fileTransferManager.cancelTransfer(
                    transferId
            );
            return;
        }

        throw new AgentProtocolException(
                "Команда FILE_CANCEL не содержит fileId или transferId"
        );
    }

    private void downloadFile(
            String fileId,
            String fileName,
            String downloadUrl,
            String encryptionKey,
            String iv) {

        try {
            fileDownloadManager.downloadFile(
                    fileId,
                    fileName,
                    downloadUrl,
                    encryptionKey,
                    iv,
                    createProgressListener()
            );

        } catch (Exception e) {
            AgentLog.error(
                    "Ошибка скачивания файла "
                            + fileName
                            + ": "
                            + safeMessage(e),
                    e
            );
        }
    }

    private FileDownloadProgressListener
    createProgressListener() {

        return new FileDownloadProgressListener() {

            @Override
            public void onProgress(
                    String fileId,
                    String fileName,
                    long downloadedBytes,
                    long totalBytes,
                    int percent) {

                progressSender.sendFileProgress(
                        fileId,
                        fileName,
                        downloadedBytes,
                        totalBytes,
                        percent
                );
            }

            @Override
            public void onComplete(
                    String fileId,
                    String fileName) {

                progressSender
                        .sendFileDownloadComplete(
                                fileId,
                                fileName
                        );
            }
        };
    }

    private String getRequiredText(
            JsonNode json,
            String fieldName,
            String commandName) {

        JsonNode fieldNode =
                getRequiredNode(
                        json,
                        fieldName,
                        commandName
                );

        if (!fieldNode.isTextual()) {
            throw new AgentProtocolException(
                    "Поле "
                            + fieldName
                            + " команды "
                            + commandName
                            + " должно содержать строку"
            );
        }

        String value =
                fieldNode.asText();

        if (value.isBlank()) {
            throw new AgentProtocolException(
                    "Поле "
                            + fieldName
                            + " команды "
                            + commandName
                            + " не должно быть пустым"
            );
        }

        return value;
    }

    private long getRequiredLong(
            JsonNode json,
            String fieldName,
            String commandName) {

        JsonNode fieldNode =
                getRequiredNode(
                        json,
                        fieldName,
                        commandName
                );

        if (!fieldNode.isIntegralNumber()) {
            throw new AgentProtocolException(
                    "Поле "
                            + fieldName
                            + " команды "
                            + commandName
                            + " должно содержать целое число"
            );
        }

        return fieldNode.asLong();
    }

    private JsonNode getRequiredNode(
            JsonNode json,
            String fieldName,
            String commandName) {

        if (json == null
                || !json.isObject()) {

            throw new AgentProtocolException(
                    "Команда "
                            + commandName
                            + " не содержит корректный JSON-объект"
            );
        }

        JsonNode fieldNode =
                json.get(fieldName);

        if (fieldNode == null
                || fieldNode.isNull()) {

            throw new AgentProtocolException(
                    "Команда "
                            + commandName
                            + " не содержит обязательное поле "
                            + fieldName
            );
        }

        return fieldNode;
    }

    private String getOptionalText(
            JsonNode json,
            String fieldName) {

        if (json == null
                || !json.isObject()) {

            throw new AgentProtocolException(
                    "Получена некорректная файловая команда"
            );
        }

        JsonNode fieldNode =
                json.get(fieldName);

        if (fieldNode == null
                || fieldNode.isNull()) {

            return null;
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
                ? null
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