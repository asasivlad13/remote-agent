package com.agent.command;

import com.fasterxml.jackson.databind.JsonNode;

public interface CommandHandler {

    String getAction();

    void handle(JsonNode command) throws Exception;
}