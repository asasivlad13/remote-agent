package com.agent.command.handler;

import com.agent.command.CommandHandler;
import com.agent.control.service.PowerControlService;
import com.fasterxml.jackson.databind.JsonNode;

public class SoftWakeHandler implements CommandHandler {

    private static final String ACTION = "SOFT_WAKE";

    private final PowerControlService powerControlService;

    public SoftWakeHandler(
            PowerControlService powerControlService) {
        this.powerControlService = powerControlService;
    }

    @Override
    public String getAction() {
        return ACTION;
    }

    @Override
    public void handle(JsonNode command) {
        powerControlService.deactivateSoftSleep();
    }
}