
package com.agent.app;

import com.agent.exception.VideoStreamException;
import com.agent.ipc.PcRenameIpcHandler;
import com.agent.logging.AgentLog;
import com.agent.network.client.AgentWebSocketClient;
import com.agent.video.VideoStreamService;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

public class AgentRuntime {

    private static final long RECONNECT_INTERVAL_SECONDS = 5L;
    private static final long VIDEO_RETRY_INTERVAL_SECONDS = 15L;

    private final AgentWebSocketClient webSocketClient;
    private final VideoStreamService videoStreamService;
    private final PcRenameIpcHandler pcRenameIpcHandler;
    private final AtomicBoolean shutdownStarted = new AtomicBoolean(false);
    private final CountDownLatch shutdownSignal = new CountDownLatch(1);

    private Thread reconnectThread;
    private Thread pcRenameThread;
    private long nextVideoRetryNanos = 0L;

    public AgentRuntime(
            AgentWebSocketClient webSocketClient,
            VideoStreamService videoStreamService,
            PcRenameIpcHandler pcRenameIpcHandler) {
        if (webSocketClient == null) {
            throw new IllegalArgumentException("WebSocket client must not be null");
        }
        if (pcRenameIpcHandler == null) {
            throw new IllegalArgumentException("PC rename IPC handler must not be null");
        }
        this.webSocketClient = webSocketClient;
        this.videoStreamService = videoStreamService;
        this.pcRenameIpcHandler = pcRenameIpcHandler;
    }

    public void start() {
        registerShutdownHook();
        startPcRenameHandler();
        webSocketClient.connect();
        startReconnectMonitor();
        AgentLog.info("Процесс агента запущен");
        AgentLog.separator();
        awaitShutdown();
    }

    public void shutdown() {
        if (!shutdownStarted.compareAndSet(false, true)) {
            return;
        }
        AgentLog.info("Завершение работы агента");
        try {
            pcRenameIpcHandler.stop();
            if (pcRenameThread != null) {
                pcRenameThread.interrupt();
            }
            if (reconnectThread != null) {
                reconnectThread.interrupt();
            }
            closeWebSocket();
            stopVideo();
            AgentLog.success("Работа агента завершена");
        } finally {
            shutdownSignal.countDown();
        }
    }

    private void startPcRenameHandler() {
        pcRenameThread = new Thread(
                pcRenameIpcHandler,
                "agent-pc-rename-ipc"
        );
        pcRenameThread.setDaemon(true);
        pcRenameThread.start();
        AgentLog.info("IPC переименования компьютера запущен");
    }

    private void startReconnectMonitor() {
        reconnectThread = new Thread(
                this::monitorConnection,
                "agent-reconnect-monitor"
        );
        reconnectThread.setDaemon(true);
        reconnectThread.start();
        AgentLog.info("Контроль WebSocket и видеопотока включён (период: "
                + RECONNECT_INTERVAL_SECONDS + " сек.)");
    }

    private void monitorConnection() {
        while (!shutdownStarted.get()) {
            try {
                if (shutdownSignal.await(RECONNECT_INTERVAL_SECONDS, TimeUnit.SECONDS)) {
                    break;
                }
                if (shutdownStarted.get()) {
                    break;
                }
                if (webSocketClient.isRegistrationRejected()) {
                    AgentLog.warn("Переподключение остановлено: сервер отклонил регистрацию. Необходим повторный вход в аккаунт");
                    break;
                }

                if (webSocketClient.isOpen()) {
                    monitorVideo();
                    continue;
                }
                if (!webSocketClient.isClosed()) {
                    continue;
                }
                AgentLog.info("Сервер недоступен. Попытка переподключения...");
                boolean connected = webSocketClient.reconnectBlocking();
                if (shutdownStarted.get()) {
                    break;
                }
                if (connected) {
                    AgentLog.success("WebSocket-соединение восстановлено");
                } else {
                    AgentLog.warn("Переподключение не удалось; следующая попытка позже");
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            } catch (Exception e) {
                if (!shutdownStarted.get()) {
                    AgentLog.warn("Ошибка переподключения: " + safeMessage(e));
                }
            }
        }
    }

    private void monitorVideo() {
        if (videoStreamService == null || shutdownStarted.get()
                || !webSocketClient.isOpen()
                || !webSocketClient.isRegistrationConfirmed()
                || !webSocketClient.isVideoRequested()
                || videoStreamService.isRunning()) {
            return;
        }

        long now = System.nanoTime();
        if (now - nextVideoRetryNanos < 0L) {
            return;
        }
        nextVideoRetryNanos = now + TimeUnit.SECONDS.toNanos(VIDEO_RETRY_INTERVAL_SECONDS);

        AgentLog.warn("Видеопоток неожиданно остановился; выполняется восстановление");
        webSocketClient.recoverVideoIfRequested();

        if (videoStreamService.isRunning()) {
            AgentLog.success("Видеопоток восстановлен автоматически");
        } else if (webSocketClient.isVideoRequested()) {
            AgentLog.warn("GStreamer не запустился; повторная попытка позже");
        }
    }

    private void awaitShutdown() {
        try {
            shutdownSignal.await();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            AgentLog.warn("Ожидание завершения агента было прервано");
            shutdown();
        }
    }

    private void closeWebSocket() {
        try {
            if (webSocketClient.isOpen()) {
                webSocketClient.closeBlocking();
            } else {
                webSocketClient.close();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            AgentLog.warn("Закрытие WebSocket было прервано");
        } catch (Exception e) {
            AgentLog.error("Ошибка закрытия WebSocket: " + safeMessage(e), e);
        }
    }

    private void stopVideo() {
        try {
            if (videoStreamService != null && videoStreamService.isRunning()) {
                videoStreamService.stop();
            }
        } catch (VideoStreamException e) {
            AgentLog.error("Ошибка остановки видеопотока: " + safeMessage(e), e);
        }
    }

    private void registerShutdownHook() {
        Runtime.getRuntime().addShutdownHook(
                new Thread(this::shutdown, "agent-shutdown-hook")
        );
    }

    private String safeMessage(Exception exception) {
        String message = exception.getMessage();
        return message == null || message.isBlank()
                ? exception.getClass().getSimpleName() : message;
    }
}
