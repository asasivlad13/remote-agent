package com.agent.file.service;

import com.agent.logging.AgentLog;
import com.agent.ui.service.DesktopNotification;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.file.Paths;
import java.util.Base64;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public class FileTransferManager {

    private static class TransferState {

        private String fileName;
        private long fileSize;
        private FileOutputStream outputStream;
        private long receivedBytes;
    }

    private final Map<String, TransferState> transfers =
            new ConcurrentHashMap<>();

    public void startTransfer(
            String transferId,
            String fileName,
            long fileSize) throws Exception {

        String safeFileName =
                sanitizeFileName(fileName);

        File targetDirectory =
                Paths.get(
                        System.getProperty("user.home"),
                        "Downloads",
                        "RemotePC"
                ).toFile();

        if (!targetDirectory.exists()
                && !targetDirectory.mkdirs()) {

            throw new IllegalStateException(
                    "Не удалось создать папку: "
                            + targetDirectory
                            .getAbsolutePath()
            );
        }

        File targetFile =
                new File(
                        targetDirectory,
                        safeFileName
                );

        TransferState previousState =
                transfers.remove(transferId);

        closeTransferQuietly(previousState);

        TransferState state =
                new TransferState();

        state.fileName = safeFileName;
        state.fileSize = fileSize;
        state.outputStream =
                new FileOutputStream(targetFile);

        transfers.put(
                transferId,
                state
        );

        AgentLog.info(
                "Начат приём файла: "
                        + safeFileName
                        + ", ID передачи: "
                        + transferId
        );

        AgentLog.info(
                "Ожидаемый размер файла: "
                        + fileSize
                        + " байт"
        );

        AgentLog.info(
                "Файл будет сохранён: "
                        + targetFile.getAbsolutePath()
        );
    }

    public void receiveChunk(
            String transferId,
            String base64Chunk) throws Exception {

        TransferState state =
                transfers.get(transferId);

        if (state == null) {
            AgentLog.warn(
                    "Получена часть неизвестной передачи файла: "
                            + transferId
            );
            return;
        }

        byte[] data =
                Base64.getDecoder()
                        .decode(base64Chunk);

        state.outputStream.write(data);
        state.receivedBytes += data.length;

        AgentLog.info(
                "Получена часть файла "
                        + state.fileName
                        + ": "
                        + state.receivedBytes
                        + " из "
                        + state.fileSize
                        + " байт"
        );
    }

    public void finishTransfer(
            String transferId) throws Exception {

        TransferState state =
                transfers.remove(transferId);

        if (state == null) {
            AgentLog.warn(
                    "Не найдена завершаемая передача файла: "
                            + transferId
            );
            return;
        }

        state.outputStream.flush();
        state.outputStream.close();

        AgentLog.success(
                "Приём файла завершён: "
                        + state.fileName
        );

        AgentLog.info(
                "Получено данных: "
                        + state.receivedBytes
                        + " байт"
        );

        if (state.fileSize >= 0
                && state.receivedBytes
                != state.fileSize) {

            AgentLog.warn(
                    "Размер полученного файла не совпадает с ожидаемым: "
                            + state.fileName
                            + ", ожидалось "
                            + state.fileSize
                            + ", получено "
                            + state.receivedBytes
            );
        }

        DesktopNotification.show(
                "Remote PC",
                "Файл получен: "
                        + state.fileName
                        + "<br>Папка: Downloads\\RemotePC"
        );
    }

    public void cancelTransfer(
            String transferId) {

        TransferState state =
                transfers.remove(transferId);

        if (state == null) {
            AgentLog.warn(
                    "Не найдена отменяемая передача файла: "
                            + transferId
            );
            return;
        }

        try {
            if (state.outputStream != null) {
                state.outputStream.close();
            }

            AgentLog.info(
                    "Передача файла отменена: "
                            + state.fileName
            );

        } catch (Exception e) {
            AgentLog.error(
                    "Ошибка отмены передачи файла "
                            + state.fileName
                            + ": "
                            + safeMessage(e),
                    e
            );
        }
    }

    private void closeTransferQuietly(
            TransferState state) {

        if (state == null
                || state.outputStream == null) {
            return;
        }

        try {
            state.outputStream.close();

        } catch (Exception e) {
            AgentLog.warn(
                    "Не удалось закрыть предыдущую передачу файла: "
                            + safeMessage(e)
            );
        }
    }

    private String sanitizeFileName(
            String fileName) {

        if (fileName == null
                || fileName.isBlank()) {

            return "unknown_file";
        }

        return fileName.replaceAll(
                "[\\\\/:*?\"<>|]",
                "_"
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