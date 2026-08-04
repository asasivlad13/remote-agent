package com.agent.exception;

public class AgentProtocolException
        extends AgentException {

    public AgentProtocolException(
            String message) {

        super(message);
    }

    public AgentProtocolException(
            String message,
            Throwable cause) {

        super(message, cause);
    }
}