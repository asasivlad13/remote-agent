package com.agent.command.handler;

import com.agent.command.CommandHandler;
import com.agent.control.service.KeyboardControlService;
import com.fasterxml.jackson.databind.JsonNode;

public class KeyComboHandler implements CommandHandler {

    private static final String ACTION = "KEY_COMBO";

    private final KeyboardControlService keyboardControlService;

    public KeyComboHandler(
            KeyboardControlService keyboardControlService) {
        this.keyboardControlService =
                keyboardControlService;
    }

    @Override
    public String getAction() {
        return ACTION;
    }

    @Override
    public void handle(JsonNode command)
            throws InterruptedException {
        keyboardControlService.pressCtrlAltDelete();
    }
}