package com.agent.network.service;

import com.agent.logging.AgentLog;
import com.agent.websocket.AgentMessageTypes;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.java_websocket.client.WebSocketClient;

import java.util.HashMap;
import java.util.Map;
import java.util.Timer;
import java.util.TimerTask;

public class HeartbeatService {

    private static final long HEARTBEAT_DELAY_MS =
            10_000L;

    private static final long HEARTBEAT_PERIOD_MS =
            10_000L;

    private final WebSocketClient client;
    private final ObjectMapper mapper;

    private Timer timer;

    public HeartbeatService(WebSocketClient client) {
        this(
                client,
                new ObjectMapper()
        );
    }

    public HeartbeatService(
            WebSocketClient client,
            ObjectMapper mapper) {

        this.client = client;
        this.mapper = mapper;
    }

    public synchronized void start() {
        stop();

        timer = new Timer(
                "agent-heartbeat",
                true
        );

        timer.scheduleAtFixedRate(
                new TimerTask() {
                    @Override
                    public void run() {
                        sendHeartbeat();
                    }
                },
                HEARTBEAT_DELAY_MS,
                HEARTBEAT_PERIOD_MS
        );

        AgentLog.info(
                "Служба heartbeat запущена"
        );
    }

    public synchronized void stop() {
        if (timer == null) {
            return;
        }

        timer.cancel();
        timer.purge();
        timer = null;

        AgentLog.info(
                "Служба heartbeat остановлена"
        );
    }

    private void sendHeartbeat() {
        try {
            if (!client.isOpen()) {
                return;
            }

            Map<String, String> message =
                    new HashMap<>();

            message.put(
                    "type",
                    AgentMessageTypes.HEARTBEAT
            );

            client.send(
                    mapper.writeValueAsString(message)
            );

            AgentLog.info(
                    "Heartbeat отправлен"
            );

        } catch (Exception e) {
            AgentLog.error(
                    "Ошибка отправки heartbeat: "
                            + safeMessage(e)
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