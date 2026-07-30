package com.agent.process;

import java.io.File;
import java.io.IOException;
import java.util.List;

public class ProcessRunner {

    public Process start(List<String> command) throws IOException {
        return start(command, null);
    }

    public Process start(List<String> command, File workingDirectory) throws IOException {
        if (command == null || command.isEmpty()) {
            throw new IllegalArgumentException("Process command must not be empty");
        }

        ProcessBuilder processBuilder = new ProcessBuilder(command);

        if (workingDirectory != null) {
            processBuilder.directory(workingDirectory);
        }

        processBuilder.redirectErrorStream(true);

        return processBuilder.start();
    }

    public Process start(String... command) throws IOException {
        if (command == null || command.length == 0) {
            throw new IllegalArgumentException("Process command must not be empty");
        }

        ProcessBuilder processBuilder = new ProcessBuilder(command);
        processBuilder.redirectErrorStream(true);

        return processBuilder.start();
    }
}