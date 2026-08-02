package com.agent.command.handler;

import com.agent.command.CommandHandler;
import com.agent.control.service.PowerControlService;
import com.fasterxml.jackson.databind.JsonNode;

public class SoftSleepHandler implements CommandHandler {

    private static final String ACTION = "SOFT_SLEEP";

    private final PowerControlService powerControlService;

    public SoftSleepHandler(
            PowerControlService powerControlService) {
        this.powerControlService = powerControlService;
    }

    @Override
    public String getAction() {
        return ACTION;
    }

    @Override
    public void handle(JsonNode command) {
        powerControlService.activateSoftSleep();
    }
}