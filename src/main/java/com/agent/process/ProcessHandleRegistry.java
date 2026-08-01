package com.agent.process;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public class ProcessHandleRegistry {

    private final Map<String, Process> processes = new ConcurrentHashMap<>();

    public void register(String processId, Process process) {
        validateProcessId(processId);

        if (process == null) {
            throw new IllegalArgumentException("Process must not be null");
        }

        Process previousProcess = processes.put(processId, process);

        if (previousProcess != null
                && previousProcess != process
                && previousProcess.isAlive()) {
            previousProcess.destroy();
        }
    }

    public Process get(String processId) {
        validateProcessId(processId);
        return processes.get(processId);
    }

    public boolean isRunning(String processId) {
        Process process = get(processId);
        return process != null && process.isAlive();
    }

    public Process remove(String processId) {
        validateProcessId(processId);
        return processes.remove(processId);
    }

    public void removeIfStopped(String processId) {
        Process process = get(processId);

        if (process != null && !process.isAlive()) {
            processes.remove(processId, process);
        }
    }

    private void validateProcessId(String processId) {
        if (processId == null || processId.isBlank()) {
            throw new IllegalArgumentException("Process ID must not be blank");
        }
    }
}