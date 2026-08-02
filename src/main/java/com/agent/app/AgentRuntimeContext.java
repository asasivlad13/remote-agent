package com.agent.app;

import com.agent.gamepad.service.VirtualGamepadService;
import com.agent.network.service.HeartbeatService;
import com.agent.video.VideoStreamService;
import com.agent.video.dto.ScreenInfo;
import com.agent.websocket.AgentMessageHandler;

public class AgentRuntimeContext {

    private final ScreenInfo screenInfo;
    private final AgentMessageHandler messageHandler;
    private final HeartbeatService heartbeatService;
    private final VirtualGamepadService virtualGamepadService;
    private final VideoStreamService videoStreamService;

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
        heartbeatService.stop();
        virtualGamepadService.shutdown();

        if (videoStreamService != null
                && videoStreamService.isRunning()) {
            videoStreamService.stop();
        }
    }

    public ScreenInfo getScreenInfo() {
        return screenInfo;
    }
}