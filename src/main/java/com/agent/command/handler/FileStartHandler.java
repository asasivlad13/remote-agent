package com.agent.command.handler;

import com.agent.command.CommandHandler;
import com.agent.control.service.FileCommandService;
import com.fasterxml.jackson.databind.JsonNode;

public class FileStartHandler implements CommandHandler {

    private static final String ACTION = "FILE_START";

    private final FileCommandService fileCommandService;

    public FileStartHandler(FileCommandService fileCommandService) {
        this.fileCommandService = fileCommandService;
    }

    @Override
    public String getAction() {
        return ACTION;
    }

    @Override
    public void handle(JsonNode command) throws Exception {
        fileCommandService.handleFileStart(command);
    }
}