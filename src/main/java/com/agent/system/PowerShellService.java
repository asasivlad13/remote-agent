package com.agent.system;

import com.agent.process.ProcessRunner;

import java.io.IOException;

public class PowerShellService {

    private final ProcessRunner processRunner;

    public PowerShellService() {
        this(new ProcessRunner());
    }

    public PowerShellService(ProcessRunner processRunner) {
        this.processRunner = processRunner;
    }

    public Process run(String script) throws IOException {
        if (script == null || script.isBlank()) {
            throw new IllegalArgumentException(
                    "PowerShell script must not be blank"
            );
        }

        return processRunner.start(
                "powershell.exe",
                "-NoProfile",
                "-ExecutionPolicy",
                "Bypass",
                "-Command",
                script
        );
    }
}