package com.agent.command.handler;

import com.agent.command.CommandHandler;
import com.agent.gamepad.service.VirtualGamepadService;
import com.fasterxml.jackson.databind.JsonNode;

public class GamepadDisconnectHandler implements CommandHandler {

    private static final String ACTION = "GAMEPAD_DISCONNECT";

    private final VirtualGamepadService virtualGamepadService;

    public GamepadDisconnectHandler(
            VirtualGamepadService virtualGamepadService) {
        this.virtualGamepadService = virtualGamepadService;
    }

    @Override
    public String getAction() {
        return ACTION;
    }

    @Override
    public void handle(JsonNode command) {
        virtualGamepadService.disconnect();
    }
}