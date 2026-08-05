package com.agent.file.service;

import com.agent.exception.FileOperationException;
import com.agent.file.FileDecryptService;
import com.agent.file.listener.FileDownloadProgressListener;
import com.agent.logging.AgentLog;
import com.agent.ui.service.DesktopNotification;

import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public class FileDownloadManager {

    private static final int DOWNLOAD_BUFFER_SIZE =
            64 * 1024;

    private static final long PAUSE_CHECK_DELAY_MS =
            300L;

    private static class DownloadState {

        private volatile boolean paused;
        private volatile boolean cancelled;
    }

    private final HttpClient httpClient;
    private final Map<String, DownloadState> downloads;
    private final FileDecryptService fileDecryptService;

    private final long speedLimitBytesPerSecond;

    public FileDownloadManager() {
        this(0);
    }

    public FileDownloadManager(
            long speedLimitBytesPerSecond) {

        this(
                speedLimitBytesPerSecond,
                HttpClient.newHttpClient(),
                new FileDecryptService()
        );
    }

    public FileDownloadManager(
            long speedLimitBytesPerSecond,
            HttpClient httpClient,
            FileDecryptService fileDecryptService) {

        this.speedLimitBytesPerSecond =
                speedLimitBytesPerSecond;

        this.httpClient = httpClient;
        this.fileDecryptService =
                fileDecryptService;

        this.downloads =
                new ConcurrentHashMap<>();
    }

    public void downloadFile(
            String fileId,
            String fileName,
            String downloadUrl,
            String encryptionKey,
            String iv,
            FileDownloadProgressListener progressListener) {

        String safeFileName =
                sanitizeFileName(fileName);

        DownloadState state =
                new DownloadState();

        downloads.put(fileId, state);

        Path encryptedTempPath = null;
        Path targetPath = null;

        try {
            Path targetDirectory =
                    createTargetDirectory();

            encryptedTempPath =
                    targetDirectory.resolve(
                            safeFileName + ".enc.tmp"
                    );

            targetPath =
                    targetDirectory.resolve(
                            safeFileName
                    );

            AgentLog.info(
                    "Начато скачивание зашифрованного файла: "
                            + safeFileName
                            + ", ID: "
                            + fileId
            );

            HttpResponse<InputStream> response =
                    sendDownloadRequest(downloadUrl);

            if (response.statusCode() != 200) {
                throw new FileOperationException(
                        "Ошибка скачивания файла "
                                + safeFileName
                                + ", HTTP-статус: "
                                + response.statusCode()
                );
            }

            long totalBytes = response.headers()
                    .firstValueAsLong("Content-Length")
                    .orElse(-1);

            long downloadedBytes =
                    downloadEncryptedFile(
                            fileId,
                            safeFileName,
                            encryptedTempPath,
                            response.body(),
                            totalBytes,
                            state,
                            progressListener
                    );

            if (state.cancelled) {
                deleteCancelledDownloadFiles(
                        encryptedTempPath,
                        targetPath
                );
                return;
            }

            AgentLog.info(
                    "Расшифровка файла: "
                            + safeFileName
            );

            decryptFile(
                    encryptedTempPath,
                    targetPath,
                    encryptionKey,
                    iv
            );

            Files.deleteIfExists(
                    encryptedTempPath
            );

            notifyFinalProgress(
                    progressListener,
                    fileId,
                    safeFileName,
                    downloadedBytes,
                    totalBytes
            );

            AgentLog.success(
                    "Файл скачан и расшифрован: "
                            + safeFileName
            );

            DesktopNotification.show(
                    "Remote PC",
                    "Файл получен: "
                            + safeFileName
                            + "<br>Папка: Downloads\\RemotePC"
            );

            if (progressListener != null) {
                progressListener.onComplete(
                        fileId,
                        safeFileName
                );
            }

        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();

            throw new FileOperationException(
                    "Скачивание файла было прервано: "
                            + safeFileName,
                    e
            );

        } catch (FileOperationException e) {
            throw e;

        } catch (Exception e) {
            throw new FileOperationException(
                    "Не удалось скачать и обработать файл "
                            + safeFileName,
                    e
            );

        } finally {
            downloads.remove(fileId);
        }
    }

    public void pauseDownload(String fileId) {
        DownloadState state =
                downloads.get(fileId);

        if (state == null) {
            AgentLog.warn(
                    "Не удалось приостановить скачивание: "
                            + fileId
                            + " не найден"
            );
            return;
        }

        state.paused = true;

        AgentLog.info(
                "Скачивание файла приостановлено: "
                        + fileId
        );
    }

    public void resumeDownload(String fileId) {
        DownloadState state =
                downloads.get(fileId);

        if (state == null) {
            AgentLog.warn(
                    "Не удалось продолжить скачивание: "
                            + fileId
                            + " не найден"
            );
            return;
        }

        state.paused = false;

        AgentLog.info(
                "Скачивание файла продолжено: "
                        + fileId
        );
    }

    public void cancelDownload(String fileId) {
        DownloadState state =
                downloads.get(fileId);

        if (state == null) {
            AgentLog.warn(
                    "Не удалось отменить скачивание: "
                            + fileId
                            + " не найден"
            );
            return;
        }

        state.cancelled = true;
        state.paused = false;

        AgentLog.info(
                "Запрошена отмена скачивания файла: "
                        + fileId
        );
    }

    private Path createTargetDirectory() {
        try {
            Path targetDirectory = Path.of(
                    System.getProperty("user.home"),
                    "Downloads",
                    "RemotePC"
            );

            Files.createDirectories(
                    targetDirectory
            );

            return targetDirectory;

        } catch (Exception e) {
            throw new FileOperationException(
                    "Не удалось создать папку для загрузки файлов",
                    e
            );
        }
    }

    private HttpResponse<InputStream> sendDownloadRequest(
            String downloadUrl) {

        try {
            HttpRequest request =
                    HttpRequest.newBuilder()
                            .uri(URI.create(downloadUrl))
                            .GET()
                            .build();

            return httpClient.send(
                    request,
                    HttpResponse.BodyHandlers.ofInputStream()
            );

        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();

            throw new FileOperationException(
                    "HTTP-запрос скачивания файла был прерван",
                    e
            );

        } catch (Exception e) {
            throw new FileOperationException(
                    "Не удалось выполнить HTTP-запрос скачивания файла",
                    e
            );
        }
    }

    private long downloadEncryptedFile(
            String fileId,
            String safeFileName,
            Path encryptedTempPath,
            InputStream responseStream,
            long totalBytes,
            DownloadState state,
            FileDownloadProgressListener progressListener)
            throws Exception {

        long downloadedBytes = 0;
        int lastPercent = -1;

        long speedWindowStart =
                System.currentTimeMillis();

        long speedWindowBytes = 0;

        try (InputStream inputStream = responseStream;
             OutputStream outputStream =
                     Files.newOutputStream(
                             encryptedTempPath
                     )) {

            byte[] buffer =
                    new byte[DOWNLOAD_BUFFER_SIZE];

            while (true) {
                if (state.cancelled) {
                    AgentLog.info(
                            "Скачивание файла отменено: "
                                    + safeFileName
                    );
                    break;
                }

                waitWhilePaused(state);

                if (state.cancelled) {
                    break;
                }

                int read =
                        inputStream.read(buffer);

                if (read == -1) {
                    break;
                }

                outputStream.write(
                        buffer,
                        0,
                        read
                );

                downloadedBytes += read;
                speedWindowBytes += read;

                if (totalBytes > 0) {
                    int percent = (int) (
                            downloadedBytes
                                    * 100
                                    / totalBytes
                    );

                    if (percent != lastPercent) {
                        lastPercent = percent;

                        logDownloadProgress(
                                safeFileName,
                                downloadedBytes,
                                totalBytes,
                                percent
                        );

                        notifyProgress(
                                progressListener,
                                fileId,
                                safeFileName,
                                downloadedBytes,
                                totalBytes,
                                percent
                        );
                    }

                } else {
                    AgentLog.info(
                            "Скачано зашифрованных данных для "
                                    + safeFileName
                                    + ": "
                                    + formatBytes(
                                    downloadedBytes
                            )
                    );
                }

                long[] speedState =
                        applySpeedLimit(
                                speedWindowStart,
                                speedWindowBytes
                        );

                speedWindowStart =
                        speedState[0];

                speedWindowBytes =
                        speedState[1];
            }
        }

        return downloadedBytes;
    }

    private void waitWhilePaused(
            DownloadState state)
            throws InterruptedException {

        while (state.paused
                && !state.cancelled) {

            Thread.sleep(
                    PAUSE_CHECK_DELAY_MS
            );
        }
    }

    private long[] applySpeedLimit(
            long speedWindowStart,
            long speedWindowBytes)
            throws InterruptedException {

        if (speedLimitBytesPerSecond <= 0) {
            return new long[]{
                    speedWindowStart,
                    speedWindowBytes
            };
        }

        long elapsed =
                System.currentTimeMillis()
                        - speedWindowStart;

        if (elapsed >= 1000) {
            return new long[]{
                    System.currentTimeMillis(),
                    0
            };
        }

        if (speedWindowBytes
                < speedLimitBytesPerSecond) {

            return new long[]{
                    speedWindowStart,
                    speedWindowBytes
            };
        }

        long sleepMilliseconds =
                1000 - elapsed;

        if (sleepMilliseconds > 0) {
            Thread.sleep(
                    sleepMilliseconds
            );
        }

        return new long[]{
                System.currentTimeMillis(),
                0
        };
    }

    private void decryptFile(
            Path encryptedTempPath,
            Path targetPath,
            String encryptionKey,
            String iv) {

        try (InputStream encryptedInputStream =
                     Files.newInputStream(
                             encryptedTempPath
                     );
             OutputStream decryptedOutputStream =
                     Files.newOutputStream(
                             targetPath
                     )) {

            fileDecryptService.decrypt(
                    encryptedInputStream,
                    decryptedOutputStream,
                    encryptionKey,
                    iv
            );

        } catch (Exception e) {
            throw new FileOperationException(
                    "Не удалось расшифровать скачанный файл: "
                            + targetPath.getFileName(),
                    e
            );
        }
    }

    private void notifyProgress(
            FileDownloadProgressListener listener,
            String fileId,
            String fileName,
            long downloadedBytes,
            long totalBytes,
            int percent) {

        if (listener == null) {
            return;
        }

        listener.onProgress(
                fileId,
                fileName,
                downloadedBytes,
                totalBytes,
                percent
        );
    }

    private void notifyFinalProgress(
            FileDownloadProgressListener listener,
            String fileId,
            String fileName,
            long downloadedBytes,
            long totalBytes) {

        notifyProgress(
                listener,
                fileId,
                fileName,
                downloadedBytes,
                totalBytes,
                100
        );
    }

    private void logDownloadProgress(
            String fileName,
            long downloadedBytes,
            long totalBytes,
            int percent) {

        AgentLog.info(
                "Скачивание "
                        + fileName
                        + ": "
                        + percent
                        + "%, "
                        + formatBytes(downloadedBytes)
                        + " из "
                        + formatBytes(totalBytes)
        );
    }

    private void deleteCancelledDownloadFiles(
            Path encryptedTempPath,
            Path targetPath) {

        try {
            Files.deleteIfExists(
                    encryptedTempPath
            );

            Files.deleteIfExists(
                    targetPath
            );

        } catch (Exception e) {
            throw new FileOperationException(
                    "Не удалось удалить файлы отменённой загрузки",
                    e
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

    private String formatBytes(long bytes) {
        if (bytes < 0) {
            return "неизвестно";
        }

        if (bytes < 1024) {
            return bytes + " B";
        }

        double kilobytes =
                bytes / 1024.0;

        if (kilobytes < 1024) {
            return String.format(
                    "%.1f KB",
                    kilobytes
            );
        }

        double megabytes =
                kilobytes / 1024.0;

        if (megabytes < 1024) {
            return String.format(
                    "%.1f MB",
                    megabytes
            );
        }

        double gigabytes =
                megabytes / 1024.0;

        return String.format(
                "%.2f GB",
                gigabytes
        );
    }
}