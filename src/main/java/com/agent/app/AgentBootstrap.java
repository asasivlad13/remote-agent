
package com.agent.app;

import com.agent.auth.model.AgentAuthCredential;
import com.agent.exception.AgentAuthenticationException;
import com.agent.config.AgentConfig;
import com.agent.identity.DeviceCredentialStore;
import com.agent.identity.InstallationIdProvider;
import com.agent.ipc.PcRenameIpcHandler;
import com.agent.logging.AgentLog;
import com.agent.network.client.AgentWebSocketClient;
import com.agent.network.service.MacAddressProvider;
import com.agent.pc.service.PcRenameClient;
import com.agent.video.VideoStreamService;
import com.agent.video.service.GStreamerManager;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

public class AgentBootstrap {

    public void start() {
        printHeader();

        AgentConfig config = AgentConfig.load();

        UUID installationId = resolveInstallationId();

        String videoStreamName = config.getVideoStreamName(installationId);

        printConfig(config, videoStreamName);

        String macAddress = resolveMacAddress();

        DeviceCredentialStore credentialStore = new DeviceCredentialStore();

        AgentAuthCredential authCredential = resolveAuthCredential();

        VideoStreamService videoStreamService = createVideoStreamService(
                config,
                videoStreamName
        );

        AgentWebSocketClient webSocketClient = createWebSocketClient(
                config,
                installationId,
                macAddress,
                authCredential,
                credentialStore,
                videoStreamName,
                videoStreamService
        );

        PcRenameClient renameClient = new PcRenameClient(
                config.getApiUrl(),
                credentialStore,
                installationId
        );

        PcRenameIpcHandler pcRenameIpcHandler = new PcRenameIpcHandler(
                renameClient,
                webSocketClient
        );

        AgentRuntime runtime = new AgentRuntime(
                webSocketClient,
                videoStreamService,
                pcRenameIpcHandler
        );

        runtime.start();
    }

    private UUID resolveInstallationId() {
        UUID installationId = InstallationIdProvider.getInstallationId();

        AgentLog.success(
                "Идентификатор установки агента: " + installationId
        );

        return installationId;
    }

    private String resolveMacAddress() {
        String macAddress = MacAddressProvider.getMacAddress();

        if (macAddress != null) {
            AgentLog.success("MAC-адрес определён: " + macAddress);
        } else {
            AgentLog.info(
                    "MAC-адрес отсутствует; installationId используется как идентификатор установки"
            );
        }

        return macAddress;
    }

    private AgentAuthCredential resolveAuthCredential() {
        try {
            BufferedReader reader = new BufferedReader(
                    new InputStreamReader(
                            System.in,
                            StandardCharsets.UTF_8
                    )
            );

            String token = reader.readLine();

            if (token == null || token.isBlank()) {
                throw new AgentAuthenticationException(
                        "Не получен токен авторизации от Desktop GUI"
                );
            }

            AgentLog.success("Токен авторизации получен от Desktop GUI");

            return AgentAuthCredential.legacyJwt(token);

        } catch (IOException e) {
            throw new AgentAuthenticationException(
                    "Не удалось получить токен авторизации",
                    e
            );
        }
    }

    private VideoStreamService createVideoStreamService(
            AgentConfig config,
            String videoStreamName
    ) {
        if (!config.isVideoEnabled()) {
            AgentLog.info("Видеотрансляция отключена конфигурацией");
            return null;
        }

        GStreamerManager gstreamerManager = new GStreamerManager(
                config.getGstLaunchPath(),
                config.getGstreamerWebrtcPort(),
                videoStreamName,
                config.getGstreamerWidth(),
                config.getGstreamerHeight(),
                config.getGstreamerFps()
        );

        AgentLog.info("Сервис видеотрансляции создан");

        return new VideoStreamService(gstreamerManager);
    }

    private AgentWebSocketClient createWebSocketClient(
            AgentConfig config,
            UUID installationId,
            String macAddress,
            AgentAuthCredential authCredential,
            DeviceCredentialStore credentialStore,
            String videoStreamName,
            VideoStreamService videoStreamService
    ) {
        AgentLog.info("Создание WebSocket-клиента агента");

        return new AgentWebSocketClient(
                config.getWsUrl(),
                config.getApiUrl(),
                config.getPcName(),
                installationId,
                macAddress,
                authCredential,
                credentialStore,
                config.getVideoPublicUrl(),
                videoStreamName,
                videoStreamService
        );
    }

    private void printHeader() {
        AgentLog.separator();
        AgentLog.raw("     Remote PC Agent v2.0");
        AgentLog.separator();
    }

    private void printConfig(
            AgentConfig config,
            String videoStreamName
    ) {
        AgentLog.success("Конфигурация загружена");
        AgentLog.info("Server WS: " + config.getWsUrl());
        AgentLog.info("Server API: " + config.getApiUrl());
        AgentLog.info("PC name: " + config.getPcName());
        AgentLog.info("Video enabled: " + config.isVideoEnabled());
        AgentLog.info("Video public URL: " + config.getVideoPublicUrl());
        AgentLog.info("Video stream name: " + videoStreamName);
        AgentLog.info("gst-launch path: " + config.getGstLaunchPath());
        AgentLog.info("GStreamer WebRTC port: " + config.getGstreamerWebrtcPort());
        AgentLog.info(
                "GStreamer resolution: "
                        + config.getGstreamerWidth()
                        + "x"
                        + config.getGstreamerHeight()
        );
        AgentLog.info("GStreamer FPS: " + config.getGstreamerFps());
    }
}
