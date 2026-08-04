package com.agent.exception;

public class FileOperationException
        extends AgentException {

    public FileOperationException(
            String message) {

        super(message);
    }

    public FileOperationException(
            String message,
            Throwable cause) {

        super(message, cause);
    }
}