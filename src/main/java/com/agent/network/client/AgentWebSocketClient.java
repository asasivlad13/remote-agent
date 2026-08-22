package com.agent.network.client;

import com.agent.app.AgentRuntimeContext;
import com.agent.app.AgentRuntimeFactory;
import com.agent.auth.model.AgentAuthCredential;
import com.agent.logging.AgentLog;
import com.agent.video.VideoStreamService;
import org.java_websocket.client.WebSocketClient;
import org.java_websocket.handshake.ServerHandshake;

import java.net.URI;
import java.util.UUID;

public class AgentWebSocketClient extends WebSocketClient {

    private final AgentRuntimeFactory runtimeFactory;

    private AgentRuntimeContext runtimeContext;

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
        AgentLog.success(
                "Соединение с WebSocket-сервером установлено"
        );

        try {
            runtimeContext = runtimeFactory.create(this);

            AgentLog.success(
                    "Рабочее окружение агента инициализировано"
            );

        } catch (Exception e) {
            AgentLog.error(
                    "Не удалось инициализировать рабочее окружение агента: "
                            + safeMessage(e),
                    e
            );

            close();
        }
    }

    @Override
    public void onMessage(String message) {
        AgentRuntimeContext context = runtimeContext;

        if (context == null) {
            AgentLog.error(
                    "Рабочее окружение агента не инициализировано"
            );
            return;
        }

        context.handleMessage(message);
    }

    @Override
    public void onClose(
            int code,
            String reason,
            boolean remote) {

        String closeReason =
                reason == null || reason.isBlank()
                        ? "причина не указана"
                        : reason;

        AgentLog.warn(
                "WebSocket-соединение закрыто: "
                        + closeReason
                        + ", код: "
                        + code
                        + ", удалённое закрытие: "
                        + remote
        );

        shutdownRuntime();
    }

    @Override
    public void onError(Exception exception) {
        AgentLog.error(
                "Ошибка WebSocket: "
                        + safeMessage(exception),
                exception
        );
    }

    private void shutdownRuntime() {
        AgentRuntimeContext context =
                runtimeContext;

        runtimeContext = null;

        if (context != null) {
            context.shutdown();
        }
    }

    private String safeMessage(
            Exception exception) {

        if (exception == null) {
            return "неизвестная ошибка";
        }

        String message =
                exception.getMessage();

        return message == null || message.isBlank()
                ? exception.getClass().getSimpleName()
                : message;
    }
}