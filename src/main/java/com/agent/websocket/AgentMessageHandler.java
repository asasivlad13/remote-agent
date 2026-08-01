package com.agent.websocket;

import com.agent.control.service.CommandDispatcher;
import com.agent.file.service.RemoteFileBrowserService;
import com.agent.ui.service.NotificationService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

public class AgentMessageHandler {

    private final ObjectMapper mapper;
    private final CommandDispatcher commandDispatcher;
    private final RemoteFileBrowserService remoteFileBrowserService;
    private final NotificationService notificationService;

    public AgentMessageHandler(CommandDispatcher commandDispatcher,
                               RemoteFileBrowserService remoteFileBrowserService,
                               NotificationService notificationService) {
        this(
                new ObjectMapper(),
                commandDispatcher,
                remoteFileBrowserService,
                notificationService
        );
    }

    public AgentMessageHandler(ObjectMapper mapper,
                               CommandDispatcher commandDispatcher,
                               RemoteFileBrowserService remoteFileBrowserService,
                               NotificationService notificationService) {
        this.mapper = mapper;
        this.commandDispatcher = commandDispatcher;
        this.remoteFileBrowserService = remoteFileBrowserService;
        this.notificationService = notificationService;
    }

    public void handle(String message) {
        System.out.println("← Received: " + message);

        try {
            JsonNode json = mapper.readTree(message);

            if (handleStatus(json)) {
                return;
            }

            if (!json.has("type")) {
                System.out.println(
                        "  → Message has no type field, skipping"
                );
                return;
            }

            String type = json.get("type").asText();

            switch (type) {
                case "REMOTE_FILE_LIST":
                    remoteFileBrowserService.handleRemoteFileList(json);
                    break;

                case "REMOTE_FILE_DOWNLOAD":
                    remoteFileBrowserService.handleRemoteFileDownload(json);
                    break;

                case "command":
                    handleCommand(json);
                    break;

                case "settings":
                    handleSettings(json);
                    break;

                case "notification":
                    notificationService.handleNotification(json);
                    break;

                default:
                    System.out.println(
                            "  → Unknown message type: " + type
                    );
                    break;
            }

        } catch (Exception e) {
            System.err.println(
                    "✗ Error processing message: "
                            + e.getMessage()
            );
            e.printStackTrace();
        }
    }

    private boolean handleStatus(JsonNode json) {
        if (!json.has("status")) {
            return false;
        }

        String status = json.get("status").asText();

        System.out.println(
                "✓ Server status: " + status
        );

        return true;
    }

    private void handleCommand(JsonNode json)
            throws Exception {
        if (!json.has("action")) {
            System.out.println(
                    "  → Command has no action field"
            );
            return;
        }

        String action = json.get("action").asText();

        commandDispatcher.dispatch(
                action,
                json
        );
    }

    private void handleSettings(JsonNode json) {
        String resolution = json.has("resolution")
                ? json.get("resolution").asText()
                : "unknown";

        System.out.println(
                "Settings requested by client: "
                        + resolution
        );
    }
}