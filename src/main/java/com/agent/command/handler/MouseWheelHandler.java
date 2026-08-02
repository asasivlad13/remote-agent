package com.agent.command.handler;

import com.agent.command.CommandHandler;
import com.agent.control.service.MouseControlService;
import com.fasterxml.jackson.databind.JsonNode;

public class MouseWheelHandler implements CommandHandler {

    private static final String ACTION = "MOUSE_WHEEL";

    private final MouseControlService mouseControlService;

    public MouseWheelHandler(
            MouseControlService mouseControlService) {
        this.mouseControlService = mouseControlService;
    }

    @Override
    public String getAction() {
        return ACTION;
    }

    @Override
    public void handle(JsonNode command) {
        mouseControlService.wheel(command);
    }
}