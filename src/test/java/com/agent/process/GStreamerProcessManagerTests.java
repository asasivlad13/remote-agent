package com.agent.process;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

class GStreamerProcessManagerTests {

    private final List<Process> processes = new ArrayList<>();

    @AfterEach
    void tearDown() throws Exception {
        for (Process process : processes) {
            if (process.isAlive()) {
                process.destroyForcibly();

                assertTrue(
                        process.waitFor(5, TimeUnit.SECONDS)
                );
            }
        }
    }

    @Test
    void stopTerminatesManagedProcess() throws Exception {
        ProcessHandleRegistry registry =
                new ProcessHandleRegistry();

        GStreamerProcessManager manager =
                new GStreamerProcessManager(
                        new ProcessRunner(), registry
                );

        Process process = startProcess(manager, registry);

        assertTrue(process.isAlive());
        assertTrue(manager.isRunning());

        manager.stop();

        assertFalse(process.isAlive());
        assertFalse(manager.isRunning());
        assertNull(registry.get("gstreamer"));
    }

    @Test
    void stoppingProcessPreservesIndependentProcess()
            throws Exception {
        ProcessHandleRegistry firstRegistry =
                new ProcessHandleRegistry();

        ProcessHandleRegistry secondRegistry =
                new ProcessHandleRegistry();

        GStreamerProcessManager firstManager =
                new GStreamerProcessManager(
                        new ProcessRunner(), firstRegistry
                );

        GStreamerProcessManager secondManager =
                new GStreamerProcessManager(
                        new ProcessRunner(), secondRegistry
                );

        Process first = startProcess(
                firstManager, firstRegistry
        );

        Process second = startProcess(
                secondManager, secondRegistry
        );

        firstManager.start(
                childCommand(),
                javaExecutable(),
                "test"
        );

        assertSame(
                first, firstRegistry.get("gstreamer")
        );

        firstManager.stop();

        assertFalse(first.isAlive());
        assertFalse(firstManager.isRunning());

        assertTrue(second.isAlive());
        assertTrue(secondManager.isRunning());

        secondManager.stop();

        assertFalse(second.isAlive());
        assertFalse(secondManager.isRunning());
    }

    private Process startProcess(
            GStreamerProcessManager manager,
            ProcessHandleRegistry registry
    ) throws Exception {
        manager.start(
                childCommand(),
                javaExecutable(),
                "test"
        );

        Process process = registry.get("gstreamer");

        assertNotNull(process);

        processes.add(process);

        assertTrue(process.isAlive());

        return process;
    }

    private String javaExecutable() {
        return Path.of(
                System.getProperty("java.home"),
                "bin",
                "java.exe"
        ).toString();
    }

    private List<String> childCommand() throws Exception {
        String classpath = Path.of(
                TestChild.class
                        .getProtectionDomain()
                        .getCodeSource()
                        .getLocation()
                        .toURI()
        ).toString();

        return List.of(
                javaExecutable(),
                "-cp",
                classpath,
                TestChild.class.getName()
        );
    }

    public static final class TestChild {

        public static void main(String[] args)
                throws InterruptedException {
            new CountDownLatch(1).await();
        }
    }
}
