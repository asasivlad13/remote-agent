package com.agent.exception;

public class VideoStreamException
        extends AgentException {

    public VideoStreamException(
            String message) {

        super(message);
    }

    public VideoStreamException(
            String message,
            Throwable cause) {

        super(message, cause);
    }
}