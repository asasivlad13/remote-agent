package com.agent.command.handler;

import com.agent.command.CommandHandler;
import com.agent.control.service.KeyboardControlService;
import com.agent.exception.AgentProtocolException;
import com.fasterxml.jackson.databind.JsonNode;

public class KeyPressHandler implements CommandHandler {

    private static final String ACTION = "KEY_PRESS";

    private final KeyboardControlService keyboardControlService;

    public KeyPressHandler(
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
        try {
            keyboardControlService.press(command);

        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();

            throw new AgentProtocolException(
                    "Выполнение команды KEY_PRESS было прервано",
                    e
            );
        }
    }
}