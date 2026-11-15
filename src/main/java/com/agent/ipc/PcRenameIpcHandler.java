
package com.agent.ipc;

import com.agent.logging.AgentLog;
import com.agent.network.client.AgentWebSocketClient;
import com.agent.pc.service.PcRenameClient;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

public final class PcRenameIpcHandler implements Runnable {

    private static final long POLL_INTERVAL_MS = 500L;
    private static final long MAX_REQUEST_SIZE = 16_384L;

    private final ObjectMapper mapper = new ObjectMapper();
    private final PcRenameClient renameClient;
    private final AgentWebSocketClient webSocketClient;
    private final Path requestPath;
    private final Path processingPath;
    private final Path resultPath;
    private final Path stopRequestPath;
    private final AtomicBoolean running = new AtomicBoolean(false);

    public PcRenameIpcHandler(
            PcRenameClient renameClient,
            AgentWebSocketClient webSocketClient
    ) {
        this.renameClient = renameClient;
        this.webSocketClient = webSocketClient;

        String appData = System.getenv("APPDATA");
        Path base = appData != null && !appData.isBlank()
                ? Path.of(appData)
                : Path.of(System.getProperty("user.home"), "AppData", "Roaming");

        Path directory = base.resolve("RemotePcAgent");

        this.requestPath = directory.resolve("pc-rename-request.json");
        this.processingPath = directory.resolve("pc-rename-processing.json");
        this.resultPath = directory.resolve("pc-rename-result.json");
        this.stopRequestPath = directory.resolve("agent-stop-request.json");
    }

    public void stop() {
        running.set(false);
    }

    @Override
    public void run() {
        if (!running.compareAndSet(false, true)) {
            return;
        }

        while (running.get()) {
            try {
                if (processStopRequest()) {
                    return;
                }

                processRequest();
                Thread.sleep(POLL_INTERVAL_MS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            } catch (Exception e) {
                AgentLog.warn("Ошибка IPC переименования: " + safeMessage(e));
            }
        }

        running.set(false);
    }

    private boolean processStopRequest() throws IOException {
        if (!Files.exists(stopRequestPath)) {
            return false;
        }

        Files.deleteIfExists(stopRequestPath);

        AgentLog.info("Получена команда штатного завершения от Desktop GUI");
        System.exit(0);

        return true;
    }

    private void processRequest() throws IOException {
        if (!Files.exists(requestPath) || Files.exists(processingPath)) {
            return;
        }

        try {
            moveFile(requestPath, processingPath);
        } catch (IOException e) {
            return;
        }

        String requestId = null;

        try {
            if (Files.size(processingPath) > MAX_REQUEST_SIZE) {
                writeResult(null, false, "Размер запроса превышает допустимый предел", null);
                return;
            }

            JsonNode request = mapper.readTree(processingPath.toFile());

            if (request == null || !request.isObject()) {
                writeResult(null, false, "Некорректный формат запроса", null);
                return;
            }

            JsonNode requestIdNode = request.get("requestId");
            JsonNode nameNode = request.get("name");

            if (requestIdNode == null || !requestIdNode.isTextual()
                    || requestIdNode.asText().isBlank()
                    || requestIdNode.asText().length() > 64) {
                writeResult(null, false, "Некорректный идентификатор запроса", null);
                return;
            }

            requestId = requestIdNode.asText();

            if (nameNode == null || !nameNode.isTextual()) {
                writeResult(requestId, false, "Не указано название компьютера", null);
                return;
            }

            String newName = nameNode.asText().trim();

            if (newName.isBlank() || newName.length() > 100) {
                writeResult(requestId, false, "Название должно содержать от 1 до 100 символов", null);
                return;
            }

            renameClient.rename(newName);
            webSocketClient.updatePcName(newName);

            writeResult(requestId, true, null, newName);
            AgentLog.success("Название компьютера изменено через Desktop GUI");

        } catch (Exception e) {
            AgentLog.warn("Не удалось переименовать компьютер: " + safeMessage(e));
            writeResult(requestId, false, safeMessage(e), null);
        } finally {
            Files.deleteIfExists(processingPath);
        }
    }

    private void writeResult(
            String requestId,
            boolean success,
            String error,
            String name
    ) throws IOException {
        Files.createDirectories(resultPath.getParent());

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("requestId", requestId);
        result.put("success", success);
        result.put("error", error);
        result.put("name", name);

        Path temp = Files.createTempFile(
                resultPath.getParent(),
                "pc-rename-result-",
                ".tmp"
        );

        try {
            mapper.writeValue(temp.toFile(), result);
            moveFile(temp, resultPath);
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    private void moveFile(Path source, Path target) throws IOException {
        try {
            Files.move(
                    source,
                    target,
                    StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE
            );
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(
                    source,
                    target,
                    StandardCopyOption.REPLACE_EXISTING
            );
        }
    }

    private String safeMessage(Exception exception) {
        String message = exception.getMessage();
        return message == null || message.isBlank()
                ? exception.getClass().getSimpleName()
                : message;
    }
}
