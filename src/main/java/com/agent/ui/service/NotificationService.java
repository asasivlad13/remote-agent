package com.agent.ui.service;

import com.agent.config.AgentConstants;
import com.agent.logging.AgentLog;
import com.fasterxml.jackson.databind.JsonNode;

public class NotificationService {

    public void handleNotification(JsonNode json) {
        String message = extractMessage(json);

        AgentLog.info(
                "Получено уведомление: " + message
        );

        DesktopNotification.show(
                AgentConstants.APPLICATION_NAME,
                message
        );
    }

    private String extractMessage(JsonNode json) {
        if (json == null
                || !json.has("message")
                || json.get("message").isNull()) {

            return "Получено уведомление без текста";
        }

        String message =
                json.get("message").asText();

        return message == null || message.isBlank()
                ? "Получено уведомление без текста"
                : message;
    }
}