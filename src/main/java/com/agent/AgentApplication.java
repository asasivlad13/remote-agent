package com.agent;

import com.agent.app.AgentBootstrap;
import com.agent.logging.AgentLog;

public class AgentApplication {

    public static void main(String[] args) {
        try {
            new AgentBootstrap().start();

        } catch (Exception e) {
            AgentLog.error(
                    "Критическая ошибка запуска агента: "
                            + safeMessage(e),
                    e
            );
        }
    }

    private static String safeMessage(Exception exception) {
        String message = exception.getMessage();

        return message == null || message.isBlank()
                ? exception.getClass().getSimpleName()
                : message;
    }
}