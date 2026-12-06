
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
import com.agent.status.AgentStatusStore;
import com.agent.video.VideoStreamService;
import com.agent.video.service.GStreamerManager;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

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

        StartupRequest startup = readStartupRequest();

        DeviceCredentialStore credentialStore = new DeviceCredentialStore(
                installationId, config.getApiUrl(), config.getWsUrl(),
                startup.email(), startup.remember()
        );

        AgentAuthCredential authCredential;
        if (startup.restore()) {
            try {
                authCredential = AgentAuthCredential.deviceCredential(credentialStore.restore());
                AgentLog.success("Сохранённая авторизация восстановлена");
            } catch (AgentAuthenticationException ex) {
                AgentStatusStore status = new AgentStatusStore(config.getPcName());
                status.updateRegistrationError(ex.getMessage());
                status.publish(false, false, 0L, false, false);
                throw ex;
            }
        } else {
            credentialStore.clearSaved();
            authCredential = AgentAuthCredential.legacyJwt(startup.token());
            AgentLog.success("Токен авторизации получен от Desktop GUI");
        }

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

    private record StartupRequest(String email, String token, boolean remember, boolean restore) {
    }

    private StartupRequest readStartupRequest() {
        try {
            BufferedReader reader = new BufferedReader(
                    new InputStreamReader(System.in, StandardCharsets.UTF_8)
            );
            String line = reader.readLine();
            if (line == null || line.isBlank() || line.length() > 16_384) {
                throw new AgentAuthenticationException("Не получены данные авторизации от Desktop GUI");
            }
            if (!line.startsWith("{")) {
                return new StartupRequest("", line, false, false);
            }
            JsonNode request = new ObjectMapper().readTree(line);
            String mode = request.path("mode").asText("");
            String email = request.path("email").asText("").strip();
            if (email.isBlank() || email.length() > 254 || email.contains("\n") || email.contains("\r")) {
                throw new AgentAuthenticationException("Некорректные данные аккаунта");
            }
            if ("restore".equals(mode)) {
                return new StartupRequest(email, "", true, true);
            }
            String token = request.path("token").asText("");
            if (!"login".equals(mode) || token.isBlank()) {
                throw new AgentAuthenticationException("Некорректный запрос авторизации");
            }
            boolean remember = request.path("remember").asBoolean(false);
            return new StartupRequest(email, token, remember, false);
        } catch (IOException ex) {
            throw new AgentAuthenticationException("Не удалось прочитать данные авторизации от Desktop GUI");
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
