package com.agent.command.handler;

import com.agent.command.CommandHandler;
import com.agent.control.service.FileCommandService;
import com.fasterxml.jackson.databind.JsonNode;

public class FileEndHandler implements CommandHandler {

    private static final String ACTION = "FILE_END";

    private final FileCommandService fileCommandService;

    public FileEndHandler(FileCommandService fileCommandService) {
        this.fileCommandService = fileCommandService;
    }

    @Override
    public String getAction() {
        return ACTION;
    }

    @Override
    public void handle(JsonNode command) throws Exception {
        fileCommandService.handleFileEnd(command);
    }
}