package com.agent.command.handler;

import com.agent.command.CommandHandler;
import com.agent.control.service.MouseControlService;
import com.agent.exception.AgentProtocolException;
import com.fasterxml.jackson.databind.JsonNode;

public class MouseClickHandler implements CommandHandler {

    private static final String ACTION = "MOUSE_CLICK";

    private final MouseControlService mouseControlService;

    public MouseClickHandler(
            MouseControlService mouseControlService) {
        this.mouseControlService = mouseControlService;
    }

    @Override
    public String getAction() {
        return ACTION;
    }

    @Override
    public void handle(JsonNode command) {
        try {
            mouseControlService.click(command);

        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();

            throw new AgentProtocolException(
                    "Выполнение команды MOUSE_CLICK было прервано",
                    e
            );
        }
    }
}