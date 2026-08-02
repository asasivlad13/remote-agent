package com.agent.command.handler;

import com.agent.command.CommandHandler;
import com.agent.control.service.FileCommandService;
import com.fasterxml.jackson.databind.JsonNode;

public class FileCancelHandler implements CommandHandler {

    private static final String ACTION = "FILE_CANCEL";

    private final FileCommandService fileCommandService;

    public FileCancelHandler(FileCommandService fileCommandService) {
        this.fileCommandService = fileCommandService;
    }

    @Override
    public String getAction() {
        return ACTION;
    }

    @Override
    public void handle(JsonNode command) {
        fileCommandService.handleFileCancel(command);
    }
}