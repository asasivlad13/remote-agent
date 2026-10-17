package com.agent.network.client;

import com.agent.app.AgentRuntimeContext;
import com.agent.app.AgentRuntimeFactory;
import com.agent.auth.model.AgentAuthCredential;
import com.agent.logging.AgentLog;
import com.agent.video.VideoStreamService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.java_websocket.client.WebSocketClient;
import org.java_websocket.handshake.ServerHandshake;

import java.net.ConnectException;
import java.net.URI;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

public class AgentWebSocketClient extends WebSocketClient {

    private final AgentRuntimeFactory runtimeFactory;
    private final VideoStreamService videoStreamService;
    private final ObjectMapper messageMapper = new ObjectMapper();
    private final AtomicBoolean registrationConfirmed = new AtomicBoolean(false);
    private final AtomicBoolean videoRequested = new AtomicBoolean(false);
    private final AtomicBoolean connectionUnavailableLogged = new AtomicBoolean(false);

    // Все операции запуска/остановки согласованы с закрытием WebSocket.
    private final Object videoControlLock = new Object();
    private volatile AgentRuntimeContext runtimeContext;

    public AgentWebSocketClient(
            String serverUrl,
            String apiUrl,
            String pcName,
            UUID installationId,
            String macAddress,
            AgentAuthCredential authCredential,
            String webrtcUrl,
            String streamName,
            VideoStreamService videoStreamService) {

        super(URI.create(serverUrl));
        this.videoStreamService = videoStreamService;
        this.runtimeFactory = new AgentRuntimeFactory(
                apiUrl,
                pcName,
                installationId,
                macAddress,
                authCredential,
                webrtcUrl,
                streamName,
                videoStreamService
        );
    }

    @Override
    public void onOpen(ServerHandshake handshake) {
        connectionUnavailableLogged.set(false);
        synchronized (videoControlLock) {
            registrationConfirmed.set(false);
            videoRequested.set(false);
            // На новом соединении видео не должно продолжаться без разрешения.
            stopVideoLocked();
        }
        AgentLog.success("Соединение с WebSocket-сервером установлено");

        try {
            runtimeContext = runtimeFactory.create(this);
            AgentLog.success("Рабочее окружение агента инициализировано");
        } catch (Exception e) {
            AgentLog.error(
                    "Не удалось инициализировать рабочее окружение агента: " + safeMessage(e), e
            );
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
                AgentLog.warn("Сервер отклонил регистрацию агента");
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

            // Не меняем существующее provisioning-обработку регистрации.
            context.handleMessage(message);
            synchronized (videoControlLock) {
                if (!isOpen() || !registrationConfirmed.compareAndSet(false, true)) {
                    return;
                }
                videoRequested.set(false);
            }
            AgentLog.success("Регистрация подтверждена; ожидаем разрешения на просмотр");
            return;
        }

        JsonNode type = json.get("type");
        if (type != null && type.isTextual() && "video_control".equals(type.asText())) {
            handleVideoControl(json);
            return;
        }

        context.handleMessage(message);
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
            } else if ("stop".equals(action)) {
                videoRequested.set(false);
                stopVideoLocked();
            } else {
                AgentLog.warn("Неизвестная команда video_control: " + action);
            }
        }
    }

    public boolean isRegistrationConfirmed() {
        return registrationConfirmed.get();
    }

    public boolean isVideoRequested() {
        return videoRequested.get();
    }

    // Вызывается watchdog. Проверка разрешения и запуск атомарны относительно stop.
    public void recoverVideoIfRequested() {
        synchronized (videoControlLock) {
            if (isOpen() && registrationConfirmed.get() && videoRequested.get()) {
                startVideoLocked();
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
            // videoRequested остаётся true: watchdog повторит попытку.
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
        if (isConnectionRefused(reason)) {
            logServerUnavailableOnce();
        } else {
            String closeReason = reason == null || reason.isBlank()
                    ? "причина не указана" : reason;
            AgentLog.warn("WebSocket-соединение закрыто: " + closeReason
                    + ", код: " + code + ", удалённое закрытие: " + remote);
        }
        shutdownRuntime();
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
            stopVideoLocked();
        }
        AgentRuntimeContext context = runtimeContext;
        runtimeContext = null;
        if (context != null) {
            context.shutdown();
        }
    }

    private String safeMessage(Exception exception) {
        if (exception == null) {
            return "неизвестная ошибка";
        }
        String message = exception.getMessage();
        return message == null || message.isBlank()
                ? exception.getClass().getSimpleName() : message;
    }
}
