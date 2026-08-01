package com.agent.system;

import com.agent.process.ProcessRunner;

import java.io.IOException;

public class ShellCommandService {

    private final ProcessRunner processRunner;

    public ShellCommandService() {
        this(new ProcessRunner());
    }

    public ShellCommandService(ProcessRunner processRunner) {
        this.processRunner = processRunner;
    }

    public Process run(String command) throws IOException {
        if (command == null || command.isBlank()) {
            throw new IllegalArgumentException(
                    "CMD command must not be blank"
            );
        }

        return processRunner.start(
                "cmd.exe",
                "/c",
                command
        );
    }
}