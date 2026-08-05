package com.agent.app;

import com.agent.exception.VideoStreamException;
import com.agent.logging.AgentLog;
import com.agent.network.client.AgentWebSocketClient;
import com.agent.video.VideoStreamService;

import java.util.concurrent.atomic.AtomicBoolean;

public class AgentRuntime {

    private final AgentWebSocketClient webSocketClient;
    private final VideoStreamService videoStreamService;

    private final AtomicBoolean shutdownStarted =
            new AtomicBoolean(false);

    public AgentRuntime(
            AgentWebSocketClient webSocketClient,
            VideoStreamService videoStreamService) {

        if (webSocketClient == null) {
            throw new IllegalArgumentException(
                    "WebSocket client must not be null"
            );
        }

        this.webSocketClient = webSocketClient;
        this.videoStreamService = videoStreamService;
    }

    public void start() {
        registerShutdownHook();
        startVideoIfEnabled();

        webSocketClient.connect();

        AgentLog.success(
                "Агент успешно запущен"
        );
        AgentLog.separator();
    }

    public void shutdown() {
        if (!shutdownStarted.compareAndSet(
                false,
                true
        )) {
            return;
        }

        AgentLog.info(
                "Завершение работы агента"
        );

        closeWebSocket();
        stopVideo();

        AgentLog.success(
                "Работа агента завершена"
        );
    }

    private void startVideoIfEnabled() {
        if (videoStreamService == null) {
            AgentLog.info(
                    "Видеотрансляция отключена конфигурацией"
            );
            return;
        }

        if (!videoStreamService.isRunning()) {
            videoStreamService.start();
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

            AgentLog.warn(
                    "Закрытие WebSocket было прервано"
            );

        } catch (Exception e) {
            AgentLog.error(
                    "Ошибка закрытия WebSocket: "
                            + safeMessage(e),
                    e
            );
        }
    }

    private void stopVideo() {
        try {
            if (videoStreamService != null
                    && videoStreamService.isRunning()) {

                videoStreamService.stop();
            }

        } catch (VideoStreamException e) {
            AgentLog.error(
                    "Ошибка остановки видеопотока: "
                            + safeMessage(e),
                    e
            );
        }
    }

    private void registerShutdownHook() {
        Runtime.getRuntime().addShutdownHook(
                new Thread(
                        this::shutdown,
                        "agent-shutdown-hook"
                )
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