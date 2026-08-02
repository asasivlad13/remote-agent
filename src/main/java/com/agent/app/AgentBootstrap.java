package com.agent.app;

import com.agent.auth.service.AuthClient;
import com.agent.config.AgentConfig;
import com.agent.logging.AgentLog;
import com.agent.network.client.AgentWebSocketClient;
import com.agent.network.service.MacAddressProvider;
import com.agent.video.VideoStreamService;
import com.agent.video.service.GStreamerManager;

public class AgentBootstrap {

    public void start() throws Exception {
        printHeader();

        AgentConfig config = AgentConfig.load();
        printConfig(config);

        String macAddress = resolveMacAddress();
        String token = authenticate(config);

        VideoStreamService videoStreamService =
                createVideoStreamService(config);

        AgentWebSocketClient webSocketClient =
                createWebSocketClient(
                        config,
                        macAddress,
                        token,
                        videoStreamService
                );

        AgentRuntime runtime = new AgentRuntime(
                webSocketClient,
                videoStreamService
        );

        runtime.start();
    }

    private String resolveMacAddress() {
        String macAddress =
                MacAddressProvider.getMacAddress();

        AgentLog.success(
                "MAC-адрес определён: " + macAddress
        );

        return macAddress;
    }

    private String authenticate(AgentConfig config)
            throws Exception {

        String token =
                new AuthClient(config).getToken();

        AgentLog.success(
                "Токен авторизации получен"
        );

        return token;
    }

    private VideoStreamService createVideoStreamService(
            AgentConfig config) {

        if (!config.isVideoEnabled()) {
            AgentLog.info(
                    "Видеотрансляция отключена конфигурацией"
            );
            return null;
        }

        GStreamerManager gstreamerManager =
                new GStreamerManager(
                        config.getGstLaunchPath(),
                        config.getGstreamerHttpPort(),
                        config.getGstreamerWebrtcPort(),
                        config.getVideoStreamName(),
                        config.getGstreamerWidth(),
                        config.getGstreamerHeight(),
                        config.getGstreamerFps(),
                        config.isGstreamerRunWebServer(),
                        config.getGstreamerWebServerPort()
                );

        AgentLog.info(
                "Сервис видеотрансляции создан"
        );

        return new VideoStreamService(
                gstreamerManager
        );
    }

    private AgentWebSocketClient createWebSocketClient(
            AgentConfig config,
            String macAddress,
            String token,
            VideoStreamService videoStreamService) {

        AgentLog.info(
                "Создание WebSocket-клиента агента"
        );

        return new AgentWebSocketClient(
                config.getWsUrl(),
                config.getPcName(),
                macAddress,
                token,
                config.getVideoPublicUrl(),
                config.getVideoStreamName(),
                videoStreamService
        );
    }

    private void printHeader() {
        AgentLog.separator();
        AgentLog.raw(
                "     Remote PC Agent v2.0"
        );
        AgentLog.separator();
    }

    private void printConfig(AgentConfig config) {
        AgentLog.success(
                "Конфигурация загружена"
        );

        AgentLog.info(
                "Server WS: "
                        + config.getWsUrl()
        );

        AgentLog.info(
                "PC name: "
                        + config.getPcName()
        );

        AgentLog.info(
                "Video enabled: "
                        + config.isVideoEnabled()
        );

        AgentLog.info(
                "Video public URL: "
                        + config.getVideoPublicUrl()
        );

        AgentLog.info(
                "Video stream name: "
                        + config.getVideoStreamName()
        );

        AgentLog.info(
                "gst-launch path: "
                        + config.getGstLaunchPath()
        );

        AgentLog.info(
                "GStreamer HTTP port: "
                        + config.getGstreamerHttpPort()
        );

        AgentLog.info(
                "GStreamer WebRTC port: "
                        + config.getGstreamerWebrtcPort()
        );

        AgentLog.info(
                "GStreamer resolution: "
                        + config.getGstreamerWidth()
                        + "x"
                        + config.getGstreamerHeight()
        );

        AgentLog.info(
                "GStreamer FPS: "
                        + config.getGstreamerFps()
        );

        AgentLog.info(
                "GStreamer run web server: "
                        + config.isGstreamerRunWebServer()
        );

        AgentLog.info(
                "GStreamer web server port: "
                        + config.getGstreamerWebServerPort()
        );
    }
}