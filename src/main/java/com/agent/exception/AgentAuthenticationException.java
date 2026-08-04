package com.agent.exception;

public class AgentAuthenticationException
        extends AgentException {

    public AgentAuthenticationException(
            String message) {

        super(message);
    }

    public AgentAuthenticationException(
            String message,
            Throwable cause) {

        super(message, cause);
    }
}