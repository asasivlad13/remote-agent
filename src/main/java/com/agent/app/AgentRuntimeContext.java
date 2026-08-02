package com.agent.app;

import com.agent.gamepad.service.VirtualGamepadService;
import com.agent.logging.AgentLog;
import com.agent.network.service.HeartbeatService;
import com.agent.video.VideoStreamService;
import com.agent.video.dto.ScreenInfo;
import com.agent.websocket.AgentMessageHandler;

import java.util.concurrent.atomic.AtomicBoolean;

public class AgentRuntimeContext {

    private final ScreenInfo screenInfo;
    private final AgentMessageHandler messageHandler;
    private final HeartbeatService heartbeatService;
    private final VirtualGamepadService virtualGamepadService;
    private final VideoStreamService videoStreamService;

    private final AtomicBoolean shutdownStarted =
            new AtomicBoolean(false);

    public AgentRuntimeContext(
            ScreenInfo screenInfo,
            AgentMessageHandler messageHandler,
            HeartbeatService heartbeatService,
            VirtualGamepadService virtualGamepadService,
            VideoStreamService videoStreamService) {

        this.screenInfo = screenInfo;
        this.messageHandler = messageHandler;
        this.heartbeatService = heartbeatService;
        this.virtualGamepadService = virtualGamepadService;
        this.videoStreamService = videoStreamService;
    }

    public void handleMessage(String message) {
        messageHandler.handle(message);
    }

    public void shutdown() {
        if (!shutdownStarted.compareAndSet(false, true)) {
            return;
        }

        AgentLog.info(
                "Завершение рабочего окружения агента"
        );

        stopHeartbeat();
        stopGamepad();
        stopVideo();

        AgentLog.success(
                "Рабочее окружение агента завершено"
        );
    }

    public ScreenInfo getScreenInfo() {
        return screenInfo;
    }

    private void stopHeartbeat() {
        try {
            heartbeatService.stop();

        } catch (Exception e) {
            AgentLog.error(
                    "Ошибка остановки heartbeat: "
                            + safeMessage(e),
                    e
            );
        }
    }

    private void stopGamepad() {
        try {
            virtualGamepadService.shutdown();

        } catch (Exception e) {
            AgentLog.error(
                    "Ошибка остановки виртуального геймпада: "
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

        } catch (Exception e) {
            AgentLog.error(
                    "Ошибка остановки видеопотока: "
                            + safeMessage(e),
                    e
            );
        }
    }

    private String safeMessage(Exception exception) {
        String message = exception.getMessage();

        return message == null || message.isBlank()
                ? exception.getClass().getSimpleName()
                : message;
    }
}