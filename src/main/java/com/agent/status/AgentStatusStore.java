
package com.agent.status;

import com.agent.logging.AgentLog;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

public final class AgentStatusStore {

    private final ObjectMapper mapper = new ObjectMapper();
    private final Path statusPath;
    private String pcName;
    private String registrationError;
    private boolean errorLogged;

    public AgentStatusStore(String pcName) {
        this.pcName = pcName;
        String appData = System.getenv("APPDATA");
        Path base = appData != null && !appData.isBlank()
                ? Path.of(appData)
                : Path.of(System.getProperty("user.home"), "AppData", "Roaming");
        this.statusPath = base.resolve("RemotePcAgent").resolve("agent-status.json");
    }

    public synchronized void updatePcName(String pcName) {
        if (pcName == null || pcName.isBlank() || pcName.trim().length() > 100) {
            throw new IllegalArgumentException("Некорректное название компьютера");
        }
        this.pcName = pcName.trim();
    }

    public synchronized void updateRegistrationError(String registrationError) {
        this.registrationError = registrationError;
    }

    public synchronized void publish(boolean websocketConnected, boolean registered,
                                     long pcId, boolean videoRequested, boolean videoRunning) {
        try {
            Files.createDirectories(statusPath.getParent());
            Map<String, Object> state = new LinkedHashMap<>();
            state.put("schemaVersion", 1);
            state.put("pcName", pcName);
            state.put("pcId", registered && pcId > 0 ? pcId : null);
            state.put("websocketConnected", websocketConnected);
            state.put("registrationConfirmed", registered);
            state.put("registrationError", registrationError);
            state.put("videoRequested", videoRequested);
            state.put("videoRunning", videoRunning);
            state.put("processId", ProcessHandle.current().pid());
            state.put("updatedAt", Instant.now().toString());

            Path temp = Files.createTempFile(statusPath.getParent(), "agent-status-", ".tmp");
            try {
                mapper.writeValue(temp.toFile(), state);
                try {
                    Files.move(temp, statusPath, StandardCopyOption.REPLACE_EXISTING,
                            StandardCopyOption.ATOMIC_MOVE);
                } catch (AtomicMoveNotSupportedException ex) {
                    Files.move(temp, statusPath, StandardCopyOption.REPLACE_EXISTING);
                }
                errorLogged = false;
            } finally {
                Files.deleteIfExists(temp);
            }
        } catch (IOException | RuntimeException ex) {
            if (!errorLogged) {
                AgentLog.warn("Не удалось обновить статус для Desktop GUI: " + ex.getMessage());
                errorLogged = true;
            }
        }
    }
}
