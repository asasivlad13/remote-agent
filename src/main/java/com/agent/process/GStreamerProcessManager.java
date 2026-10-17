package com.agent.process;

import com.agent.logging.AgentLog;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.util.List;
import java.util.concurrent.TimeUnit;

public class GStreamerProcessManager {

    private static final String GST_PROCESS_ID = "gstreamer";
    private static final long STOP_TIMEOUT_MS = 1_000L;

    private final ProcessRunner processRunner;
    private final ProcessHandleRegistry processRegistry;

    public GStreamerProcessManager() {
        this(new ProcessRunner(), new ProcessHandleRegistry());
    }

    public GStreamerProcessManager(
            ProcessRunner processRunner,
            ProcessHandleRegistry processRegistry) {

        if (processRunner == null || processRegistry == null) {
            throw new IllegalArgumentException(
                    "ProcessRunner и ProcessHandleRegistry не должны быть null"
            );
        }

        this.processRunner = processRunner;
        this.processRegistry = processRegistry;
    }

    public synchronized void start(
            List<String> command,
            String gstLaunchPath,
            String streamName) throws IOException {

        File executableFile = new File(gstLaunchPath);
        if (!executableFile.isFile()) {
            throw new IOException(
                    "Исполняемый файл GStreamer не найден: " + gstLaunchPath
            );
        }

        if (isRunning()) {
            AgentLog.info("GStreamer уже запущен");
            return;
        }

        // Удаляем только запись о действительно завершённом процессе.
        // Чужие процессы gst-launch-1.0.exe не затрагиваем.
        processRegistry.removeIfStopped(GST_PROCESS_ID);

        AgentLog.info("Запуск команды GStreamer");
        AgentLog.raw(String.join(" ", command));

        Process process = processRunner.start(
                command,
                executableFile.getParentFile()
        );

        processRegistry.register(GST_PROCESS_ID, process);
        startLogReader(process, streamName);

        AgentLog.success("Процесс GStreamer запущен (PID=" + process.pid() + ")");
    }

    public synchronized void stop() {
        Process process = processRegistry.get(GST_PROCESS_ID);

        if (process == null) {
            return;
        }

        if (!process.isAlive()) {
            processRegistry.removeIfStopped(GST_PROCESS_ID);
            return;
        }

        try {
            process.destroy();

            boolean stopped = process.waitFor(
                    STOP_TIMEOUT_MS,
                    TimeUnit.MILLISECONDS
            );

            if (!stopped && process.isAlive()) {
                AgentLog.warn(
                        "GStreamer не завершился вовремя, "
                                + "выполняется принудительная остановка PID="
                                + process.pid()
                );

                process.destroyForcibly();
                process.waitFor(STOP_TIMEOUT_MS, TimeUnit.MILLISECONDS);
            }

            if (!process.isAlive()) {
                AgentLog.success("Процесс GStreamer остановлен (PID=" + process.pid() + ")");
            } else {
                // Не удаляем ссылку на живой процесс: иначе следующий start()
                // может запустить второй GStreamer поверх первого.
                AgentLog.warn(
                        "Процесс GStreamer всё ещё работает (PID="
                                + process.pid() + ")"
                );
            }

        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            AgentLog.warn("Остановка GStreamer была прервана");

        } catch (Exception e) {
            AgentLog.error(
                    "Ошибка остановки GStreamer: " + safeMessage(e),
                    e
            );

        } finally {
            // Убираем регистрацию исключительно после фактического завершения.
            processRegistry.removeIfStopped(GST_PROCESS_ID);
        }
    }

    public synchronized boolean isRunning() {
        return processRegistry.isRunning(GST_PROCESS_ID);
    }

    private void startLogReader(
            Process processToRead,
            String streamName) {

        Thread logThread = new Thread(() -> {
            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(processToRead.getInputStream()))) {

                String line;
                while ((line = reader.readLine()) != null) {
                    AgentLog.raw("[GStreamer] " + line);

                    if (line.contains("erroneous pipeline")) {
                        AgentLog.error("Обнаружена ошибка GStreamer pipeline");
                    }

                    if (line.contains("registered as [Producer]")) {
                        AgentLog.success(
                                "WebRTC producer зарегистрирован: " + streamName
                        );
                    }
                }

            } catch (Exception e) {
                if (processToRead.isAlive()) {
                    AgentLog.error(
                            "Ошибка чтения журнала GStreamer: " + safeMessage(e)
                    );
                }

            } finally {
                processRegistry.removeIfStopped(GST_PROCESS_ID);
            }
        }, "gstreamer-log-reader");

        logThread.setDaemon(true);
        logThread.start();
    }

    private String safeMessage(Exception exception) {
        String message = exception.getMessage();
        return message == null || message.isBlank()
                ? exception.getClass().getSimpleName()
                : message;
    }
}
