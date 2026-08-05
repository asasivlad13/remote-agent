package com.agent.exception;

public class AgentInitializationException
        extends AgentException {

    public AgentInitializationException(
            String message) {

        super(message);
    }

    public AgentInitializationException(
            String message,
            Throwable cause) {

        super(message, cause);
    }
}