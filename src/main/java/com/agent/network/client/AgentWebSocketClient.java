package com.agent.network.client;

import com.agent.app.AgentRuntimeContext;
import com.agent.app.AgentRuntimeFactory;
import com.agent.auth.model.AgentAuthCredential;
import com.agent.identity.DeviceCredentialStore;
import com.agent.logging.AgentLog;
import com.agent.status.AgentStatusStore;
import com.agent.video.VideoStreamService;
import com.agent.video.signalling.LocalWebRtcSignallingBridge;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.java_websocket.client.WebSocketClient;
import org.java_websocket.framing.CloseFrame;
import org.java_websocket.handshake.ServerHandshake;

import java.net.ConnectException;
import java.net.URI;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

public class AgentWebSocketClient extends WebSocketClient {

    private final AgentRuntimeFactory runtimeFactory;
    private final DeviceCredentialStore credentialStore;
    private final VideoStreamService videoStreamService;
    private final ObjectMapper messageMapper = new ObjectMapper();
    private final AtomicBoolean registrationConfirmed = new AtomicBoolean(false);
    private final AtomicBoolean registrationRejected = new AtomicBoolean(false);
    private final AtomicBoolean videoRequested = new AtomicBoolean(false);
    private final AtomicBoolean connectionUnavailableLogged = new AtomicBoolean(false);
    private final Object videoControlLock = new Object();
    private final LocalWebRtcSignallingBridge signallingBridge;
    private volatile AgentRuntimeContext runtimeContext;
    private final AgentStatusStore statusStore;
    private volatile long registeredPcId = 0L;

    public AgentWebSocketClient(
            String serverUrl,
            String apiUrl,
            String pcName,
            UUID installationId,
            String macAddress,
            AgentAuthCredential authCredential,
            DeviceCredentialStore credentialStore,
            String webrtcUrl,
            String streamName,
            VideoStreamService videoStreamService) {

        super(URI.create(serverUrl));
        this.videoStreamService = videoStreamService;
        this.credentialStore = credentialStore;
        this.statusStore = new AgentStatusStore(pcName);
        publishStatus();
        this.runtimeFactory = new AgentRuntimeFactory(
                apiUrl, pcName, installationId, macAddress, authCredential, credentialStore,
                webrtcUrl, streamName, videoStreamService
        );

        URI configuredVideoUri = URI.create(webrtcUrl);
        int signallingPort = configuredVideoUri.getPort();
        if (signallingPort <= 0) {
            throw new IllegalArgumentException("Порт локального WebRTC signalling не задан");
        }
        this.signallingBridge = new LocalWebRtcSignallingBridge(
                signallingPort,
                this::forwardLocalSignallingToBackend
        );
    }

    @Override
    public void onOpen(ServerHandshake handshake) {
        connectionUnavailableLogged.set(false);
        registeredPcId = 0L;
        synchronized (videoControlLock) {
            registrationConfirmed.set(false);
            videoRequested.set(false);
            signallingBridge.closeAll();
            stopVideoLocked();
        }
        publishStatus();
        AgentLog.success("Соединение с WebSocket-сервером установлено");

        try {
            runtimeContext = runtimeFactory.create(this);
            AgentLog.success("Рабочее окружение агента инициализировано");
        } catch (Exception e) {
            AgentLog.error("Не удалось инициализировать рабочее окружение агента: " + safeMessage(e), e);
            close();
        }
    }

    @Override
    public void onMessage(String message) {
        AgentRuntimeContext context = runtimeContext;
        if (context == null) {
            AgentLog.error("Рабочее окружение агента не инициализировано");
            return;
        }

        JsonNode json;
        try {
            json = messageMapper.readTree(message);
        } catch (Exception e) {
            AgentLog.warn("Получено некорректное WebSocket-сообщение");
            return;
        }
        if (json == null || !json.isObject()) {
            AgentLog.warn("Ожидался JSON-объект WebSocket-сообщения");
            return;
        }

        if (!registrationConfirmed.get()) {
            if (json.has("error")) {
                String serverError = json.get("error").asText();

                String registrationError = switch (serverError) {
                    case "Installation belongs to another user" ->
                            "Компьютер уже привязан к другому аккаунту";
                    case "Invalid agent credentials" ->
                            "Сервер отклонил авторизацию компьютера";
                    case "Device installation not found" ->
                            "Устройство не найдено на сервере";
                    case "Device credential does not match installation" ->
                            "Учётные данные не соответствуют устройству";
                    default ->
                            "Сервер отклонил регистрацию компьютера: " + serverError;
                };

                registrationRejected.set(true);
                credentialStore.forget();
                statusStore.updateRegistrationError(registrationError);
                publishStatus();

                AgentLog.warn(registrationError);
                close();
                return;
            }
            JsonNode status = json.get("status");
            JsonNode pcId = json.get("pcId");
            if (status == null || !status.isTextual()
                    || !"registered".equals(status.asText())
                    || pcId == null || !pcId.canConvertToLong()
                    || pcId.asLong() <= 0) {
                AgentLog.warn("Сообщение до подтверждения регистрации проигнорировано");
                return;
            }
            context.handleMessage(message);
            synchronized (videoControlLock) {
                if (!isOpen() || !registrationConfirmed.compareAndSet(false, true)) {
                    return;
                }
                videoRequested.set(false);
                registeredPcId = pcId.asLong();
                statusStore.updateRegistrationError(null);

                JsonNode registeredName = json.get("pcName");

                if (registeredName != null
                        && registeredName.isTextual()
                        && !registeredName.asText().isBlank()
                        && registeredName.asText().trim().length() <= 100) {
                    updatePcName(registeredName.asText().trim());
                }
            }
            publishStatus();
            AgentLog.success("Регистрация подтверждена; ожидаем разрешения на просмотр");
            return;
        }

        JsonNode type = json.get("type");
        if (type != null && type.isTextual()) {
            switch (type.asText()) {
                case "video_control" -> {
                    handleVideoControl(json);
                    return;
                }
                case "webrtc_signal_open", "webrtc_signal_send", "webrtc_signal_close" -> {
                    handleSignallingCommand(json, type.asText());
                    return;
                }
                default -> { /* Existing agent messages use existing dispatch. */ }
            }
        }
        context.handleMessage(message);
    }

    private void handleSignallingCommand(JsonNode json, String type) {
        JsonNode viewerNode = json.get("viewerId");
        if (viewerNode == null || !viewerNode.isTextual()) {
            AgentLog.warn("WebRTC signalling: отсутствует viewerId");
            return;
        }
        String viewerId = viewerNode.asText();
        if (viewerId.isBlank() || viewerId.length() > 128) {
            AgentLog.warn("WebRTC signalling: некорректный viewerId");
            return;
        }

        synchronized (videoControlLock) {
            if (!isOpen() || !registrationConfirmed.get()) {
                return;
            }
            if ("webrtc_signal_close".equals(type)) {
                signallingBridge.close(viewerId);
                return;
            }
            if (!videoRequested.get() || videoStreamService == null || !videoStreamService.isRunning()) {
                AgentLog.warn("WebRTC signalling отклонён: видеопоток не разрешён или не запущен");
                return;
            }
            if ("webrtc_signal_open".equals(type)) {
                signallingBridge.open(viewerId);
                return;
            }
            JsonNode payload = json.get("payload");
            if (payload == null || !payload.isObject()) {
                AgentLog.warn("WebRTC signalling: payload должен быть JSON-объектом");
                return;
            }
            String serialized = payload.toString();
            if (serialized.length() > 131_072) {
                AgentLog.warn("WebRTC signalling: превышен размер сообщения");
                return;
            }
            signallingBridge.send(viewerId, serialized);
        }
    }

    private void forwardLocalSignallingToBackend(String viewerId, String rawPayload) {
        if (rawPayload == null || rawPayload.length() > 131_072) {
            return;
        }
        synchronized (videoControlLock) {
            if (!isOpen() || !registrationConfirmed.get() || !videoRequested.get()) {
                return;
            }
            try {
                JsonNode payload = messageMapper.readTree(rawPayload);
                if (payload == null || !payload.isObject()) {
                    return;
                }
                ObjectNode envelope = messageMapper.createObjectNode();
                envelope.put("type", "webrtc_signal");
                envelope.put("viewerId", viewerId);
                envelope.set("payload", payload);
                send(messageMapper.writeValueAsString(envelope));
            } catch (Exception e) {
                AgentLog.warn("Не удалось передать локальный WebRTC signalling в backend");
            }
        }
    }

    private void handleVideoControl(JsonNode json) {
        JsonNode actionNode = json.get("action");
        if (actionNode == null || !actionNode.isTextual()) {
            AgentLog.warn("video_control отклонён: отсутствует строковое поле action");
            return;
        }
        String action = actionNode.asText();
        synchronized (videoControlLock) {
            if (!isOpen() || !registrationConfirmed.get()) {
                return;
            }
            if ("start".equals(action)) {
                videoRequested.set(true);
                startVideoLocked();
                publishStatus();
            } else if ("stop".equals(action)) {
                videoRequested.set(false);
                signallingBridge.closeAll();
                stopVideoLocked();
                publishStatus();
            } else {
                AgentLog.warn("Неизвестная команда video_control: " + action);
            }
        }
    }

    public boolean isRegistrationConfirmed() { return registrationConfirmed.get(); }
    public boolean isRegistrationRejected() { return registrationRejected.get(); }
    public boolean isVideoRequested() { return videoRequested.get(); }

    public void updatePcName(String pcName) {
        statusStore.updatePcName(pcName);
        runtimeFactory.updatePcName(pcName);
        publishStatus();
        AgentLog.success("Название компьютера обновлено: " + pcName);
    }

    public void recoverVideoIfRequested() {
        synchronized (videoControlLock) {
            if (isOpen() && registrationConfirmed.get() && videoRequested.get()) {
                startVideoLocked();
                publishStatus();
            }
        }
    }

    private void startVideoLocked() {
        if (videoStreamService == null) {
            AgentLog.warn("Запуск видео невозможен: VideoStreamService не настроен");
            return;
        }
        try {
            if (!videoStreamService.isRunning()) {
                videoStreamService.start();
            }
        } catch (Exception e) {
            AgentLog.error("Не удалось запустить видеопоток: " + safeMessage(e), e);
        }
    }

    private void stopVideoLocked() {
        if (videoStreamService == null) {
            return;
        }
        try {
            if (videoStreamService.isRunning()) {
                videoStreamService.stop();
            }
        } catch (Exception e) {
            AgentLog.error("Не удалось остановить видеопоток: " + safeMessage(e), e);
        }
    }

    @Override
    public void onClose(int code, String reason, boolean remote) {
        if (remote
                && code == CloseFrame.POLICY_VALIDATION
                && "Authentication revoked".equals(reason)) {

            registrationRejected.set(true);
            credentialStore.forget();

            String message =
                    "Авторизация компьютера отозвана. Войдите в аккаунт повторно";

            statusStore.updateRegistrationError(message);
            AgentLog.warn(message);

        } else if (isConnectionRefused(reason)) {
            logServerUnavailableOnce();
        } else {
            String closeReason = reason == null || reason.isBlank() ? "причина не указана" : reason;
            AgentLog.warn("WebSocket-соединение закрыто: " + closeReason
                    + ", код: " + code + ", удалённое закрытие: " + remote);
        }
        shutdownRuntime();
        publishStatus();
    }

    @Override
    public void onError(Exception exception) {
        if (isConnectionRefused(exception)) {
            logServerUnavailableOnce();
            return;
        }
        AgentLog.error("Ошибка WebSocket: " + safeMessage(exception), exception);
    }

    private void logServerUnavailableOnce() {
        if (connectionUnavailableLogged.compareAndSet(false, true)) {
            AgentLog.warn("WebSocket-сервер недоступен (соединение отклонено); ожидаем переподключения");
        }
    }

    private boolean isConnectionRefused(Exception exception) {
        Throwable current = exception;
        while (current != null) {
            if (current instanceof ConnectException && isConnectionRefused(current.getMessage())) {
                return true;
            }
            current = current.getCause();
        }
        return false;
    }

    private boolean isConnectionRefused(String message) {
        if (message == null) {
            return false;
        }
        String normalized = message.toLowerCase(Locale.ROOT);
        return normalized.contains("connection refused")
                || normalized.contains("соединение отклонено");
    }

    private void shutdownRuntime() {
        synchronized (videoControlLock) {
            videoRequested.set(false);
            registrationConfirmed.set(false);
            registeredPcId = 0L;
            signallingBridge.closeAll();
            stopVideoLocked();
        }
        AgentRuntimeContext context = runtimeContext;
        runtimeContext = null;
        if (context != null) {
            context.shutdown();
        }
    }

    private void publishStatus() {
        statusStore.publish(
                isOpen(),
                registrationConfirmed.get(),
                registeredPcId,
                videoRequested.get(),
                videoStreamService != null && videoStreamService.isRunning()
        );
    }

    private String safeMessage(Exception exception) {
        if (exception == null) {
            return "неизвестная ошибка";
        }
        String message = exception.getMessage();
        return message == null || message.isBlank() ? exception.getClass().getSimpleName() : message;
    }
}
