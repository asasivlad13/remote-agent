package com.agent.app;

import com.agent.auth.service.AuthClient;
import com.agent.config.AgentConfig;
import com.agent.identity.InstallationIdProvider;
import com.agent.logging.AgentLog;
import com.agent.network.client.AgentWebSocketClient;
import com.agent.network.service.MacAddressProvider;
import com.agent.video.VideoStreamService;
import com.agent.video.service.GStreamerManager;

import java.util.UUID;

public class AgentBootstrap {

    public void start() {
        printHeader();

        AgentConfig config = AgentConfig.load();
        printConfig(config);

        UUID installationId =
                resolveInstallationId();

        String macAddress =
                resolveMacAddress();

        String token =
                authenticate(config);

        VideoStreamService videoStreamService =
                createVideoStreamService(config);

        AgentWebSocketClient webSocketClient =
                createWebSocketClient(
                        config,
                        installationId,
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

    private UUID resolveInstallationId() {
        UUID installationId =
                InstallationIdProvider.getInstallationId();

        AgentLog.success(
                "Идентификатор установки агента: "
                        + installationId
        );

        return installationId;
    }

    private String resolveMacAddress() {
        String macAddress =
                MacAddressProvider.getMacAddress();

        AgentLog.success(
                "MAC-адрес определён: " + macAddress
        );

        return macAddress;
    }

    private String authenticate(
            AgentConfig config) {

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
                        config.getGstreamerWebrtcPort(),
                        config.getVideoStreamName(),
                        config.getGstreamerWidth(),
                        config.getGstreamerHeight(),
                        config.getGstreamerFps()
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
            UUID installationId,
            String macAddress,
            String token,
            VideoStreamService videoStreamService) {

        AgentLog.info(
                "Создание WebSocket-клиента агента"
        );

        return new AgentWebSocketClient(
                config.getWsUrl(),
                config.getPcName(),
                installationId,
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

    private void printConfig(
            AgentConfig config) {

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
    }
}