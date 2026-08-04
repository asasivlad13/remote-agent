package com.agent.gamepad.service;

import com.agent.logging.AgentLog;
import com.agent.process.ProcessRunner;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.File;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.TimeUnit;

public class GamepadProcessManager {

    private static final long PROCESS_STOP_TIMEOUT_SECONDS = 2L;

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

    public GamepadProcessManager(
            GamepadHelperLocator helperLocator,
            ProcessRunner processRunner) {

        this.helperLocator = helperLocator;
        this.processRunner = processRunner;
    }

    public synchronized boolean start() {
        if (isReady()) {
            return true;
        }

        closeWriter();
        destroyProcess();
        clearState();

        try {
            File helperFile = helperLocator.locate();

            AgentLog.info(
                    "Ожидаемый путь к Gamepad Helper: "
                            + helperFile.getAbsolutePath()
            );

            if (!helperFile.isFile()) {
                AgentLog.error(
                        "Gamepad Helper не найден: "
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

            AgentLog.success(
                    "Процесс Gamepad Helper запущен: "
                            + helperFile.getAbsolutePath()
            );

            return true;

        } catch (Exception e) {
            AgentLog.error(
                    "Не удалось запустить Gamepad Helper: "
                            + safeMessage(e),
                    e
            );

            closeWriter();
            destroyProcess();
            clearState();

            return false;
        }
    }

    public synchronized boolean send(String json) {
        if (json == null || json.isBlank()) {
            AgentLog.warn(
                    "Получена пустая команда для Gamepad Helper"
            );
            return false;
        }

        if (!isReady()) {
            AgentLog.warn(
                    "Gamepad Helper не готов к приёму команды"
            );
            return false;
        }

        try {
            writer.write(json);
            writer.newLine();
            writer.flush();

            return true;

        } catch (Exception e) {
            AgentLog.error(
                    "Ошибка отправки команды в Gamepad Helper: "
                            + safeMessage(e),
                    e
            );

            closeWriter();
            destroyProcess();
            clearState();

            return false;
        }
    }

    public synchronized void stop() {
        closeWriter();
        destroyProcess();
        clearState();

        AgentLog.info(
                "Процесс Gamepad Helper остановлен"
        );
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
                    AgentLog.raw(
                            "[gamepad-helper] " + line
                    );
                }

            } catch (Exception e) {
                if (processToRead.isAlive()) {
                    AgentLog.warn(
                            "Чтение вывода Gamepad Helper остановлено: "
                                    + safeMessage(e)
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

                AgentLog.info(
                        "Gamepad Helper завершился с кодом "
                                + exitCode
                );

            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();

                AgentLog.warn(
                        "Ожидание завершения Gamepad Helper было прервано"
                );

            } catch (Exception e) {
                AgentLog.error(
                        "Ошибка ожидания завершения Gamepad Helper: "
                                + safeMessage(e)
                );

            } finally {
                clearStateIfCurrent(processToWait);
            }
        }, "gamepad-helper-exit");

        exitThread.setDaemon(true);
        exitThread.start();
    }

    private synchronized void clearStateIfCurrent(
            Process finishedProcess) {

        if (process == finishedProcess) {
            closeWriter();
            clearState();
        }
    }

    private void closeWriter() {
        BufferedWriter currentWriter = writer;
        writer = null;

        if (currentWriter == null) {
            return;
        }

        try {
            currentWriter.close();
        } catch (Exception e) {
            AgentLog.warn(
                    "Не удалось закрыть канал Gamepad Helper: "
                            + safeMessage(e)
            );
        }
    }

    private void destroyProcess() {
        Process currentProcess = process;

        if (currentProcess == null) {
            return;
        }

        try {
            if (!currentProcess.isAlive()) {
                return;
            }

            currentProcess.destroy();

            boolean stopped = currentProcess.waitFor(
                    PROCESS_STOP_TIMEOUT_SECONDS,
                    TimeUnit.SECONDS
            );

            if (!stopped && currentProcess.isAlive()) {
                currentProcess.destroyForcibly();

                currentProcess.waitFor(
                        PROCESS_STOP_TIMEOUT_SECONDS,
                        TimeUnit.SECONDS
                );
            }

        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();

            if (currentProcess.isAlive()) {
                currentProcess.destroyForcibly();
            }

        } catch (Exception e) {
            AgentLog.warn(
                    "Не удалось корректно завершить Gamepad Helper: "
                            + safeMessage(e)
            );
        }
    }

    private void clearState() {
        process = null;
        writer = null;
    }

    private String safeMessage(Exception exception) {
        String message = exception.getMessage();

        return message == null || message.isBlank()
                ? exception.getClass().getSimpleName()
                : message;
    }
}