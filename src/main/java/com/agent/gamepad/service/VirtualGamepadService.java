package com.agent.gamepad.service;

import com.fasterxml.jackson.databind.JsonNode;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.File;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;

public class VirtualGamepadService {

    private static final String CONNECT_COMMAND =
            "{\"type\":\"connect\"}";

    private static final String DISCONNECT_COMMAND =
            "{\"type\":\"disconnect\"}";

    private static final String EXIT_COMMAND =
            "{\"type\":\"exit\"}";

    private final GamepadHelperLocator helperLocator;
    private final GamepadStateMapper stateMapper;

    private Process process;
    private BufferedWriter writer;
    private boolean connected;

    public VirtualGamepadService() {
        this(
                new GamepadHelperLocator(),
                new GamepadStateMapper()
        );
    }

    public VirtualGamepadService(GamepadHelperLocator helperLocator,
                                 GamepadStateMapper stateMapper) {
        this.helperLocator = helperLocator;
        this.stateMapper = stateMapper;
    }

    public synchronized void connect() {
        ensureStarted();

        if (writer == null) {
            System.out.println(
                    "✗ Gamepad helper writer is not ready"
            );
            return;
        }

        sendRaw(CONNECT_COMMAND);
        connected = true;
    }

    public synchronized void applyState(JsonNode json) {
        ensureStarted();

        if (writer == null) {
            System.out.println(
                    "✗ Gamepad helper writer is not ready, state skipped"
            );
            return;
        }

        if (!connected) {
            sendRaw(CONNECT_COMMAND);
            connected = true;
        }

        try {
            String stateJson = stateMapper.toJson(json);
            sendRaw(stateJson);

        } catch (Exception e) {
            System.out.println(
                    "✗ Failed to apply gamepad state: "
                            + e.getMessage()
            );
            e.printStackTrace();
        }
    }

    public synchronized void disconnect() {
        if (writer != null) {
            sendRaw(DISCONNECT_COMMAND);
        }

        connected = false;
    }

    public synchronized void shutdown() {
        try {
            if (writer != null) {
                sendRaw(DISCONNECT_COMMAND);
                sendRaw(EXIT_COMMAND);
            }
        } catch (Exception ignored) {
        }

        try {
            if (process != null && process.isAlive()) {
                process.destroy();
            }
        } catch (Exception ignored) {
        }

        process = null;
        writer = null;
        connected = false;
    }

    private synchronized void ensureStarted() {
        try {
            if (process != null
                    && process.isAlive()
                    && writer != null) {
                return;
            }

            process = null;
            writer = null;
            connected = false;

            File helperFile = helperLocator.locate();

            System.out.println(
                    "Gamepad helper expected path: "
                            + helperFile.getAbsolutePath()
            );

            if (!helperFile.exists()) {
                System.out.println(
                        "✗ Gamepad helper not found: "
                                + helperFile.getAbsolutePath()
                );
                return;
            }

            File helperDirectory = helperFile.getParentFile();

            ProcessBuilder processBuilder =
                    new ProcessBuilder(helperFile.getAbsolutePath());

            processBuilder.directory(helperDirectory);
            processBuilder.redirectErrorStream(true);

            process = processBuilder.start();

            writer = new BufferedWriter(
                    new OutputStreamWriter(
                            process.getOutputStream(),
                            StandardCharsets.UTF_8
                    )
            );

            Process startedProcess = process;

            Thread logThread = new Thread(
                    () -> readHelperOutput(startedProcess),
                    "gamepad-helper-log"
            );
            logThread.setDaemon(true);
            logThread.start();

            Thread exitThread = new Thread(
                    () -> waitHelperExit(startedProcess),
                    "gamepad-helper-exit"
            );
            exitThread.setDaemon(true);
            exitThread.start();

            System.out.println(
                    "✓ Gamepad helper process started: "
                            + helperFile.getAbsolutePath()
            );

        } catch (Exception e) {
            System.out.println(
                    "✗ Failed to start gamepad helper: "
                            + e.getMessage()
            );
            e.printStackTrace();

            process = null;
            writer = null;
            connected = false;
        }
    }

    private void readHelperOutput(Process processToRead) {
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(
                        processToRead.getInputStream(),
                        StandardCharsets.UTF_8
                )
        )) {
            String line;

            while ((line = reader.readLine()) != null) {
                System.out.println(
                        "[gamepad-helper] " + line
                );
            }

        } catch (Exception e) {
            System.out.println(
                    "[gamepad-helper] output read stopped: "
                            + e.getMessage()
            );
        }
    }

    private void waitHelperExit(Process processToWait) {
        try {
            int exitCode = processToWait.waitFor();

            System.out.println(
                    "[gamepad-helper] process exited with code "
                            + exitCode
            );

            synchronized (this) {
                if (process == processToWait) {
                    process = null;
                    writer = null;
                    connected = false;
                }
            }

        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();

            System.out.println(
                    "[gamepad-helper] wait interrupted"
            );

        } catch (Exception e) {
            System.out.println(
                    "[gamepad-helper] wait failed: "
                            + e.getMessage()
            );
        }
    }

    private void sendRaw(String json) {
        try {
            if (writer == null) {
                System.out.println(
                        "✗ Gamepad helper writer is null, cannot send: "
                                + json
                );
                return;
            }

            writer.write(json);
            writer.newLine();
            writer.flush();

        } catch (Exception e) {
            System.out.println(
                    "✗ Failed to send to gamepad helper: "
                            + e.getMessage()
            );
            e.printStackTrace();

            destroyFailedProcess();

            process = null;
            writer = null;
            connected = false;
        }
    }

    private void destroyFailedProcess() {
        try {
            if (process != null && process.isAlive()) {
                process.destroy();
            }
        } catch (Exception ignored) {
        }
    }
}