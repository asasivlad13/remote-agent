package com.agent.app;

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

    public void start() throws Exception {
        registerShutdownHook();
        startVideoIfEnabled();

        webSocketClient.connect();

        System.out.println("✓ Agent started successfully");
        System.out.println(
                "========================================="
        );
    }

    public void shutdown() {
        if (!shutdownStarted.compareAndSet(false, true)) {
            return;
        }

        System.out.println("Завершение работы агента...");

        closeWebSocket();
        stopVideo();

        System.out.println("✓ Работа агента завершена");
    }

    private void startVideoIfEnabled() throws Exception {
        if (videoStreamService == null
                || videoStreamService.isRunning()) {
            return;
        }

        videoStreamService.start();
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

        } catch (Exception e) {
            System.err.println(
                    "Ошибка закрытия WebSocket: "
                            + e.getMessage()
            );
        }
    }

    private void stopVideo() {
        try {
            if (videoStreamService != null
                    && videoStreamService.isRunning()) {
                videoStreamService.stop();
            }

        } catch (Exception e) {
            System.err.println(
                    "Ошибка остановки видеопотока: "
                            + e.getMessage()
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
}