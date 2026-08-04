package com.agent.control.service;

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

    public void handleFileStart(JsonNode json) throws Exception {
        fileTransferManager.startTransfer(
                json.get("transferId").asText(),
                json.get("fileName").asText(),
                json.get("fileSize").asLong()
        );
    }

    public void handleFileChunk(JsonNode json) throws Exception {
        fileTransferManager.receiveChunk(
                json.get("transferId").asText(),
                json.get("chunk").asText()
        );
    }

    public void handleFileEnd(JsonNode json) throws Exception {
        fileTransferManager.finishTransfer(
                json.get("transferId").asText()
        );
    }

    public void handleFileDownload(JsonNode json) {
        String fileId = json.get("fileId").asText();
        String fileName = json.get("fileName").asText();
        String downloadUrl = json.get("downloadUrl").asText();
        String encryptionKey = json.get("encryptionKey").asText();
        String iv = json.get("iv").asText();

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

    public void handleFilePause(JsonNode json) {
        fileDownloadManager.pauseDownload(
                json.get("fileId").asText()
        );
    }

    public void handleFileResume(JsonNode json) {
        fileDownloadManager.resumeDownload(
                json.get("fileId").asText()
        );
    }

    public void handleFileCancel(JsonNode json) {
        if (json.has("fileId")
                && !json.get("fileId").isNull()) {

            fileDownloadManager.cancelDownload(
                    json.get("fileId").asText()
            );
            return;
        }

        if (json.has("transferId")
                && !json.get("transferId").isNull()) {

            fileTransferManager.cancelTransfer(
                    json.get("transferId").asText()
            );
            return;
        }

        AgentLog.warn(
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

    private FileDownloadProgressListener createProgressListener() {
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

                progressSender.sendFileDownloadComplete(
                        fileId,
                        fileName
                );
            }
        };
    }

    private String safeMessage(Exception exception) {
        String message = exception.getMessage();

        return message == null || message.isBlank()
                ? exception.getClass().getSimpleName()
                : message;
    }
}