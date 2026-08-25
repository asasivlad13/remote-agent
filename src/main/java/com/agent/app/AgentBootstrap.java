package com.agent.app;

import com.agent.auth.model.AgentAuthCredential;
import com.agent.auth.service.AuthClient;
import com.agent.config.AgentConfig;
import com.agent.identity.DeviceCredentialStore;
import com.agent.identity.InstallationIdProvider;
import com.agent.logging.AgentLog;
import com.agent.network.client.AgentWebSocketClient;
import com.agent.network.service.MacAddressProvider;
import com.agent.video.VideoStreamService;
import com.agent.video.service.GStreamerManager;

import java.util.Optional;
import java.util.UUID;

public class AgentBootstrap {

    public void start() {
        printHeader();

        AgentConfig config =
                AgentConfig.load();

        UUID installationId =
                resolveInstallationId();

        String videoStreamName =
                config.getVideoStreamName(
                        installationId
                );

        printConfig(
                config,
                videoStreamName
        );

        String macAddress =
                resolveMacAddress();

        AgentAuthCredential authCredential =
                resolveAuthCredential(
                        config
                );

        VideoStreamService videoStreamService =
                createVideoStreamService(
                        config,
                        videoStreamName
                );

        AgentWebSocketClient webSocketClient =
                createWebSocketClient(
                        config,
                        installationId,
                        macAddress,
                        authCredential,
                        videoStreamName,
                        videoStreamService
                );

        AgentRuntime runtime =
                new AgentRuntime(
                        webSocketClient,
                        videoStreamService
                );

        runtime.start();
    }

    private UUID resolveInstallationId() {
        UUID installationId =
                InstallationIdProvider
                        .getInstallationId();

        AgentLog.success(
                "Идентификатор установки агента: "
                        + installationId
        );

        return installationId;
    }

    private String resolveMacAddress() {
        String macAddress =
                MacAddressProvider
                        .getMacAddress();

        if (macAddress != null) {
            AgentLog.success(
                    "MAC-адрес определён: "
                            + macAddress
            );

        } else {
            AgentLog.info(
                    "MAC-адрес отсутствует; installationId используется как идентификатор установки"
            );
        }

        return macAddress;
    }

    /*
     * Если device credential уже был выдан этой
     * установке и сохранён локально, пользовательский
     * login больше не выполняется.
     *
     * Legacy JWT используется только как временный
     * bootstrap для установки, у которой credential
     * ещё отсутствует.
     */
    private AgentAuthCredential resolveAuthCredential(
            AgentConfig config
    ) {
        DeviceCredentialStore credentialStore =
                new DeviceCredentialStore();

        Optional<String> storedCredential =
                credentialStore.load();

        if (storedCredential.isPresent()) {
            AgentLog.success(
                    "Сохранённый device credential найден"
            );

            AgentLog.info(
                    "Авторизация агента будет выполнена по device credential"
            );

            return AgentAuthCredential
                    .deviceCredential(
                            storedCredential.get()
                    );
        }

        AgentLog.info(
                "Device credential отсутствует, используется первичная legacy-авторизация"
        );

        String token =
                new AuthClient(config)
                        .getToken();

        AgentLog.success(
                "Токен первичной авторизации получен"
        );

        return AgentAuthCredential
                .legacyJwt(
                        token
                );
    }

    private VideoStreamService createVideoStreamService(
            AgentConfig config,
            String videoStreamName
    ) {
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
                        videoStreamName,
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
            AgentAuthCredential authCredential,
            String videoStreamName,
            VideoStreamService videoStreamService
    ) {
        AgentLog.info(
                "Создание WebSocket-клиента агента"
        );

        return new AgentWebSocketClient(
                config.getWsUrl(),
                config.getApiUrl(),
                config.getPcName(),
                installationId,
                macAddress,
                authCredential,
                config.getVideoPublicUrl(),
                videoStreamName,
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
            AgentConfig config,
            String videoStreamName
    ) {
        AgentLog.success(
                "Конфигурация загружена"
        );

        AgentLog.info(
                "Server WS: "
                        + config.getWsUrl()
        );

        AgentLog.info(
                "Server API: "
                        + config.getApiUrl()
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
                        + videoStreamName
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