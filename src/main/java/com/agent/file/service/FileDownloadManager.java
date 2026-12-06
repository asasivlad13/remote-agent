package com.agent.file.service;

import com.agent.config.AgentConstants;
import com.agent.exception.FileOperationException;
import com.agent.file.FileDecryptService;
import com.agent.identity.DeviceCredentialStore;
import com.agent.file.listener.FileDownloadProgressListener;
import com.agent.logging.AgentLog;
import com.agent.ui.service.DesktopNotification;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class FileDownloadManager {

    private static final int DOWNLOAD_BUFFER_SIZE =
            64 * 1024;

    private static final long PAUSE_CHECK_DELAY_MS =
            300L;

    private static final long SPEED_WINDOW_MS =
            1_000L;

    private static class DownloadState {

        private volatile boolean paused;
        private volatile boolean cancelled;
    }

    private final HttpClient httpClient;
    private final String apiUrl;
    private final DeviceCredentialStore credentialStore;
    private final UUID installationId;
    private final Map<String, DownloadState> downloads;
    private final FileDecryptService fileDecryptService;
    private final long speedLimitBytesPerSecond;

    public FileDownloadManager(
            long speedLimitBytesPerSecond,
            String apiUrl,
            DeviceCredentialStore credentialStore,
            UUID installationId
    ) {
        this.speedLimitBytesPerSecond = speedLimitBytesPerSecond;
        this.apiUrl = apiUrl;
        this.credentialStore = credentialStore;
        this.installationId = installationId;

        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();

        this.fileDecryptService = new FileDecryptService();
        this.downloads = new ConcurrentHashMap<>();
    }
    public void downloadFile(
            String fileId,
            String fileName,
            String encryptionKey,
            String iv,
            FileDownloadProgressListener progressListener) {

        String safeFileName =
                sanitizeFileName(fileName);

        DownloadState state =
                new DownloadState();

        downloads.put(
                fileId,
                state
        );

        try {
            Path targetDirectory =
                    createTargetDirectory();

            Path encryptedTempPath =
                    targetDirectory.resolve(
                            safeFileName + ".enc.tmp"
                    );

            Path targetPath =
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
                    sendDownloadRequest(fileId);

            if (response.statusCode() != 200) {
                response.body().close();
                throw new FileOperationException(
                        "Ошибка скачивания файла "
                                + safeFileName
                                + ", HTTP-статус: "
                                + response.statusCode()
                );
            }

            long totalBytes =
                    response.headers()
                            .firstValueAsLong(
                                    "Content-Length"
                            )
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

            notifyProgress(
                    progressListener,
                    fileId,
                    safeFileName,
                    downloadedBytes,
                    totalBytes,
                    100
            );

            AgentLog.success(
                    "Файл скачан и расшифрован: "
                            + safeFileName
            );

            AgentLog.info(
                    "Файл сохранён: "
                            + targetPath
            );

            DesktopNotification.show(
                    AgentConstants.APPLICATION_NAME,
                    "Файл получен: "
                            + safeFileName
                            + "<br>Папка: "
                            + AgentConstants.DOWNLOADS_DIRECTORY
                            + "\\"
                            + AgentConstants.REMOTE_PC_DIRECTORY
            );

            if (progressListener != null) {
                progressListener.onComplete(
                        fileId,
                        safeFileName
                );
            }

        } catch (FileOperationException e) {
            throw e;

        } catch (IOException e) {
            throw new FileOperationException(
                    "Не удалось завершить обработку файла "
                            + safeFileName,
                    e
            );

        } finally {
            downloads.remove(fileId);
        }
    }

    public void pauseDownload(
            String fileId) {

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

    public void resumeDownload(
            String fileId) {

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

    public void cancelDownload(
            String fileId) {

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
        Path targetDirectory =
                Path.of(
                        System.getProperty("user.home"),
                        AgentConstants.DOWNLOADS_DIRECTORY,
                        AgentConstants.REMOTE_PC_DIRECTORY
                );

        try {
            Files.createDirectories(
                    targetDirectory
            );

            return targetDirectory;

        } catch (IOException e) {
            throw new FileOperationException(
                    "Не удалось создать папку для загрузки файлов",
                    e
            );
        }
    }

    private HttpResponse<InputStream> sendDownloadRequest(String fileId) {
        try {
            UUID normalizedFileId = UUID.fromString(fileId);

            String credential = credentialStore.load()
                    .orElseThrow(() -> new FileOperationException(
                            "Устройство не авторизовано"
                    ));

            URI downloadUri = URI.create(
                    apiUrl.replaceAll("/+$", "")
                            + "/api/files/download/"
                            + normalizedFileId
            );

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(downloadUri)
                    .timeout(Duration.ofSeconds(30))
                    .header("Authorization", "Bearer " + credential)
                    .header("X-Installation-Id", installationId.toString())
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

        } catch (IllegalArgumentException e) {
            throw new FileOperationException(
                    "Некорректный идентификатор файла или адрес сервера",
                    e
            );

        } catch (IOException e) {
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
            FileDownloadProgressListener progressListener) {

        long downloadedBytes = 0;
        int lastPercent = -1;

        long speedWindowStart =
                System.currentTimeMillis();

        long speedWindowBytes = 0;

        try (InputStream inputStream =
                     responseStream;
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
                    int percent =
                            (int) (
                                    downloadedBytes
                                            * 100
                                            / totalBytes
                            );

                    if (percent != lastPercent) {
                        lastPercent = percent;

                        AgentLog.info(
                                "Скачивание "
                                        + safeFileName
                                        + ": "
                                        + percent
                                        + "%, "
                                        + formatBytes(
                                        downloadedBytes
                                )
                                        + " из "
                                        + formatBytes(
                                        totalBytes
                                )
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
                }

                long elapsed =
                        System.currentTimeMillis()
                                - speedWindowStart;

                if (speedLimitBytesPerSecond > 0) {
                    if (elapsed >= SPEED_WINDOW_MS) {
                        speedWindowStart =
                                System.currentTimeMillis();

                        speedWindowBytes = 0;

                    } else if (speedWindowBytes
                            >= speedLimitBytesPerSecond) {

                        long sleepMilliseconds =
                                SPEED_WINDOW_MS
                                        - elapsed;

                        if (sleepMilliseconds > 0) {
                            Thread.sleep(
                                    sleepMilliseconds
                            );
                        }

                        speedWindowStart =
                                System.currentTimeMillis();

                        speedWindowBytes = 0;
                    }
                }
            }

            return downloadedBytes;

        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();

            throw new FileOperationException(
                    "Скачивание файла было прервано: "
                            + safeFileName,
                    e
            );

        } catch (IOException e) {
            throw new FileOperationException(
                    "Ошибка записи зашифрованного файла "
                            + safeFileName,
                    e
            );
        }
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

        } catch (FileOperationException e) {
            throw e;

        } catch (IOException e) {
            throw new FileOperationException(
                    "Не удалось открыть файл для расшифровки: "
                            + targetPath.getFileName(),
                    e
            );
        }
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

        } catch (IOException e) {
            throw new FileOperationException(
                    "Не удалось удалить файлы отменённой загрузки",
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

    private String formatBytes(
            long bytes) {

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