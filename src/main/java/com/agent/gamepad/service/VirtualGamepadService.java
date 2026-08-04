package com.agent.gamepad.service;

import com.agent.logging.AgentLog;
import com.fasterxml.jackson.databind.JsonNode;

public class VirtualGamepadService {

    private static final String CONNECT_COMMAND =
            "{\"type\":\"connect\"}";

    private static final String DISCONNECT_COMMAND =
            "{\"type\":\"disconnect\"}";

    private static final String EXIT_COMMAND =
            "{\"type\":\"exit\"}";

    private final GamepadProcessManager processManager;
    private final GamepadStateMapper stateMapper;

    private boolean connected;

    public VirtualGamepadService() {
        this(
                new GamepadProcessManager(),
                new GamepadStateMapper()
        );
    }

    public VirtualGamepadService(
            GamepadProcessManager processManager,
            GamepadStateMapper stateMapper) {

        this.processManager = processManager;
        this.stateMapper = stateMapper;
    }

    public synchronized void connect() {
        if (!ensureStarted()) {
            return;
        }

        if (processManager.send(CONNECT_COMMAND)) {
            connected = true;

            AgentLog.success(
                    "Виртуальный геймпад подключён"
            );
        }
    }

    public synchronized void applyState(JsonNode json) {
        if (!ensureStarted()) {
            AgentLog.warn(
                    "Gamepad Helper не готов, состояние геймпада пропущено"
            );
            return;
        }

        if (!connected) {
            if (!processManager.send(CONNECT_COMMAND)) {
                return;
            }

            connected = true;
        }

        try {
            String stateJson = stateMapper.toJson(json);

            if (!processManager.send(stateJson)) {
                AgentLog.warn(
                        "Состояние виртуального геймпада не отправлено"
                );
            }

        } catch (Exception e) {
            AgentLog.error(
                    "Ошибка применения состояния геймпада: "
                            + safeMessage(e),
                    e
            );
        }
    }

    public synchronized void disconnect() {
        if (processManager.isReady()) {
            processManager.send(DISCONNECT_COMMAND);
        }

        connected = false;

        AgentLog.info(
                "Виртуальный геймпад отключён"
        );
    }

    public synchronized void shutdown() {
        if (processManager.isReady()) {
            processManager.send(DISCONNECT_COMMAND);
            processManager.send(EXIT_COMMAND);
        }

        processManager.stop();
        connected = false;

        AgentLog.info(
                "Сервис виртуального геймпада завершён"
        );
    }

    private boolean ensureStarted() {
        if (processManager.isReady()) {
            return true;
        }

        connected = false;

        return processManager.start();
    }

    private String safeMessage(Exception exception) {
        String message = exception.getMessage();

        return message == null || message.isBlank()
                ? exception.getClass().getSimpleName()
                : message;
    }
}