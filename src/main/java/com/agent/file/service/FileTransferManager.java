package com.agent.file.service;

import com.agent.config.AgentConstants;
import com.agent.exception.FileOperationException;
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
            long fileSize) {

        validateTransferId(transferId);

        String safeFileName =
                sanitizeFileName(fileName);

        try {
            File targetDirectory =
                    Paths.get(
                            System.getProperty("user.home"),
                            AgentConstants.DOWNLOADS_DIRECTORY,
                            AgentConstants.REMOTE_PC_DIRECTORY
                    ).toFile();

            if (!targetDirectory.exists()
                    && !targetDirectory.mkdirs()) {

                throw new FileOperationException(
                        "Не удалось создать папку для приёма файлов: "
                                + targetDirectory.getAbsolutePath()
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

        } catch (FileOperationException e) {
            throw e;

        } catch (Exception e) {
            throw new FileOperationException(
                    "Не удалось начать приём файла "
                            + safeFileName,
                    e
            );
        }
    }

    public void receiveChunk(
            String transferId,
            String base64Chunk) {

        validateTransferId(transferId);

        TransferState state =
                transfers.get(transferId);

        if (state == null) {
            throw new FileOperationException(
                    "Не найдена активная передача файла: "
                            + transferId
            );
        }

        if (base64Chunk == null
                || base64Chunk.isBlank()) {

            throw new FileOperationException(
                    "Получена пустая часть файла для передачи: "
                            + transferId
            );
        }

        try {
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

        } catch (IllegalArgumentException e) {
            throw new FileOperationException(
                    "Получена некорректная Base64-часть файла: "
                            + state.fileName,
                    e
            );

        } catch (Exception e) {
            throw new FileOperationException(
                    "Не удалось записать часть файла "
                            + state.fileName,
                    e
            );
        }
    }

    public void finishTransfer(
            String transferId) {

        validateTransferId(transferId);

        TransferState state =
                transfers.remove(transferId);

        if (state == null) {
            throw new FileOperationException(
                    "Не найдена завершаемая передача файла: "
                            + transferId
            );
        }

        try {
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
                    AgentConstants.APPLICATION_NAME,
                    "Файл получен: "
                            + state.fileName
                            + "<br>Папка: "
                            + AgentConstants.DOWNLOADS_DIRECTORY
                            + "\\"
                            + AgentConstants.REMOTE_PC_DIRECTORY
            );

        } catch (Exception e) {
            throw new FileOperationException(
                    "Не удалось завершить приём файла "
                            + state.fileName,
                    e
            );
        }
    }

    public void cancelTransfer(
            String transferId) {

        validateTransferId(transferId);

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
            throw new FileOperationException(
                    "Не удалось отменить передачу файла "
                            + state.fileName,
                    e
            );
        }
    }

    private void validateTransferId(
            String transferId) {

        if (transferId == null
                || transferId.isBlank()) {

            throw new FileOperationException(
                    "Не указан идентификатор передачи файла"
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
                ? exception.getClass().getSimpleName()
                : message;
    }
}