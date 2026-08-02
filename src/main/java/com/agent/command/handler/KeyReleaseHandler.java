package com.agent.command.handler;

import com.agent.command.CommandHandler;
import com.agent.control.service.KeyboardControlService;
import com.fasterxml.jackson.databind.JsonNode;

public class KeyReleaseHandler implements CommandHandler {

    private static final String ACTION = "KEY_RELEASE";

    private final KeyboardControlService keyboardControlService;

    public KeyReleaseHandler(
            KeyboardControlService keyboardControlService) {
        this.keyboardControlService =
                keyboardControlService;
    }

    @Override
    public String getAction() {
        return ACTION;
    }

    @Override
    public void handle(JsonNode command) {
        keyboardControlService.release(command);
    }
}