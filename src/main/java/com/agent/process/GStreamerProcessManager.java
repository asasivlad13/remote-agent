package com.agent.process;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.util.List;
import java.util.concurrent.TimeUnit;

public class GStreamerProcessManager {

    private static final String GST_PROCESS_ID = "gstreamer";
    private static final String GST_PROCESS_NAME = "gst-launch-1.0.exe";

    private final ProcessRunner processRunner;
    private final ProcessHandleRegistry processRegistry;

    public GStreamerProcessManager() {
        this(
                new ProcessRunner(),
                new ProcessHandleRegistry()
        );
    }

    public GStreamerProcessManager(ProcessRunner processRunner,
                                   ProcessHandleRegistry processRegistry) {
        this.processRunner = processRunner;
        this.processRegistry = processRegistry;
    }

    public synchronized void start(List<String> command,
                                   String gstLaunchPath,
                                   String streamName) throws IOException {
        File executableFile = new File(gstLaunchPath);

        if (!executableFile.exists()) {
            throw new IOException(
                    "gst-launch-1.0.exe not found: " + gstLaunchPath
            );
        }

        if (isRunning()) {
            System.out.println("GStreamer already running");
            return;
        }

        processRegistry.removeIfStopped(GST_PROCESS_ID);

        stopOldProcesses();

        System.out.println("Starting GStreamer command:");
        System.out.println(String.join(" ", command));

        Process process = processRunner.start(
                command,
                executableFile.getParentFile()
        );

        processRegistry.register(GST_PROCESS_ID, process);

        startLogReader(process, streamName);

        System.out.println("✓ GStreamer started");
    }

    public synchronized void stop() {
        Process process = processRegistry.get(GST_PROCESS_ID);

        try {
            if (process != null && process.isAlive()) {
                process.destroy();

                boolean stopped = process.waitFor(
                        1000,
                        TimeUnit.MILLISECONDS
                );

                if (!stopped && process.isAlive()) {
                    process.destroyForcibly();
                    process.waitFor(
                            1000,
                            TimeUnit.MILLISECONDS
                    );
                }

                System.out.println("✓ GStreamer stopped");
            }

        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            System.err.println("GStreamer stop interrupted");

        } catch (Exception e) {
            System.err.println(
                    "GStreamer stop error: " + e.getMessage()
            );

        } finally {
            processRegistry.remove(GST_PROCESS_ID);
            stopOldProcesses();
        }
    }

    public synchronized boolean isRunning() {
        return processRegistry.isRunning(GST_PROCESS_ID);
    }

    private void startLogReader(Process processToRead,
                                String streamName) {
        Thread logThread = new Thread(() -> {
            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(
                            processToRead.getInputStream()
                    ))) {

                String line;

                while ((line = reader.readLine()) != null) {
                    System.out.println(line);

                    if (line.contains("erroneous pipeline")) {
                        System.err.println(
                                "✗ GStreamer pipeline error detected"
                        );
                    }

                    if (line.contains("registered as [Producer]")) {
                        System.out.println(
                                "✓ WebRTC producer registered: "
                                        + streamName
                        );
                    }
                }

            } catch (Exception e) {
                if (processToRead.isAlive()) {
                    System.err.println(
                            "GStreamer log read error: "
                                    + e.getMessage()
                    );
                }

            } finally {
                processRegistry.removeIfStopped(GST_PROCESS_ID);
            }
        }, "gstreamer-log-reader");

        logThread.setDaemon(true);
        logThread.start();
    }

    private void stopOldProcesses() {
        try {
            Process cleanupProcess = processRunner.start(
                    "taskkill",
                    "/F",
                    "/IM",
                    GST_PROCESS_NAME
            );

            cleanupProcess.waitFor(
                    3,
                    TimeUnit.SECONDS
            );

            System.out.println(
                    "Checked and stopped old "
                            + GST_PROCESS_NAME
                            + " processes"
            );

        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            System.out.println(
                    "GStreamer cleanup interrupted"
            );

        } catch (Exception e) {
            System.out.println(
                    "Could not stop old "
                            + GST_PROCESS_NAME
                            + " processes: "
                            + e.getMessage()
            );
        }
    }
}