package com.agent.gamepad.service;

import com.agent.process.ProcessRunner;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.File;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.util.List;

public class GamepadProcessManager {

    private final GamepadHelperLocator helperLocator;
    private final ProcessRunner processRunner;

    private Process process;
    private BufferedWriter writer;

    public GamepadProcessManager() {
        this(
                new GamepadHelperLocator(),
                new ProcessRunner()
        );
    }

    public GamepadProcessManager(GamepadHelperLocator helperLocator,
                                 ProcessRunner processRunner) {
        this.helperLocator = helperLocator;
        this.processRunner = processRunner;
    }

    public synchronized boolean start() {
        if (isRunning() && writer != null) {
            return true;
        }

        clearState();

        try {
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
                return false;
            }

            process = processRunner.start(
                    List.of(helperFile.getAbsolutePath()),
                    helperFile.getParentFile()
            );

            writer = new BufferedWriter(
                    new OutputStreamWriter(
                            process.getOutputStream(),
                            StandardCharsets.UTF_8
                    )
            );

            Process startedProcess = process;

            startLogReader(startedProcess);
            startExitWatcher(startedProcess);

            System.out.println(
                    "✓ Gamepad helper process started: "
                            + helperFile.getAbsolutePath()
            );

            return true;

        } catch (Exception e) {
            System.out.println(
                    "✗ Failed to start gamepad helper: "
                            + e.getMessage()
            );
            e.printStackTrace();

            destroyProcess();
            clearState();

            return false;
        }
    }

    public synchronized boolean send(String json) {
        if (json == null || json.isBlank()) {
            System.out.println(
                    "✗ Empty gamepad helper command"
            );
            return false;
        }

        if (writer == null || !isRunning()) {
            System.out.println(
                    "✗ Gamepad helper writer is not ready"
            );
            return false;
        }

        try {
            writer.write(json);
            writer.newLine();
            writer.flush();

            return true;

        } catch (Exception e) {
            System.out.println(
                    "✗ Failed to send to gamepad helper: "
                            + e.getMessage()
            );
            e.printStackTrace();

            destroyProcess();
            clearState();

            return false;
        }
    }

    public synchronized void stop() {
        closeWriter();
        destroyProcess();
        clearState();
    }

    public synchronized boolean isRunning() {
        return process != null && process.isAlive();
    }

    public synchronized boolean isReady() {
        return isRunning() && writer != null;
    }

    private void startLogReader(Process processToRead) {
        Thread logThread = new Thread(() -> {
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
                if (processToRead.isAlive()) {
                    System.out.println(
                            "[gamepad-helper] output read stopped: "
                                    + e.getMessage()
                    );
                }
            }
        }, "gamepad-helper-log");

        logThread.setDaemon(true);
        logThread.start();
    }

    private void startExitWatcher(Process processToWait) {
        Thread exitThread = new Thread(() -> {
            try {
                int exitCode = processToWait.waitFor();

                System.out.println(
                        "[gamepad-helper] process exited with code "
                                + exitCode
                );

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

            } finally {
                clearStateIfCurrent(processToWait);
            }
        }, "gamepad-helper-exit");

        exitThread.setDaemon(true);
        exitThread.start();
    }

    private synchronized void clearStateIfCurrent(Process finishedProcess) {
        if (process == finishedProcess) {
            closeWriter();
            clearState();
        }
    }

    private void closeWriter() {
        if (writer == null) {
            return;
        }

        try {
            writer.close();
        } catch (Exception ignored) {
        }
    }

    private void destroyProcess() {
        if (process == null) {
            return;
        }

        try {
            if (process.isAlive()) {
                process.destroy();

                try {
                    process.waitFor();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }

                if (process.isAlive()) {
                    process.destroyForcibly();
                }
            }
        } catch (Exception ignored) {
        }
    }

    private void clearState() {
        process = null;
        writer = null;
    }
}