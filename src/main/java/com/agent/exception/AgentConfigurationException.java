package com.agent.exception;

public class AgentConfigurationException
        extends AgentException {

    public AgentConfigurationException(
            String message) {

        super(message);
    }

    public AgentConfigurationException(
            String message,
            Throwable cause) {

        super(message, cause);
    }
}