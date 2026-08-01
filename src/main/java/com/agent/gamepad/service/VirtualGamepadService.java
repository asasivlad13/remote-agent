package com.agent.gamepad.service;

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

    public VirtualGamepadService(GamepadProcessManager processManager,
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
        }
    }

    public synchronized void applyState(JsonNode json) {
        if (!ensureStarted()) {
            System.out.println(
                    "✗ Gamepad helper is not ready, state skipped"
            );
            return;
        }

        if (!connected) {
            boolean connectedSuccessfully =
                    processManager.send(CONNECT_COMMAND);

            if (!connectedSuccessfully) {
                return;
            }

            connected = true;
        }

        try {
            String stateJson = stateMapper.toJson(json);
            processManager.send(stateJson);

        } catch (Exception e) {
            System.out.println(
                    "✗ Failed to apply gamepad state: "
                            + e.getMessage()
            );
            e.printStackTrace();
        }
    }

    public synchronized void disconnect() {
        if (processManager.isReady()) {
            processManager.send(DISCONNECT_COMMAND);
        }

        connected = false;
    }

    public synchronized void shutdown() {
        if (processManager.isReady()) {
            processManager.send(DISCONNECT_COMMAND);
            processManager.send(EXIT_COMMAND);
        }

        processManager.stop();
        connected = false;
    }

    private boolean ensureStarted() {
        if (processManager.isReady()) {
            return true;
        }

        connected = false;

        return processManager.start();
    }
}