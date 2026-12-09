package com.agent.video;

import com.agent.logging.AgentLog;
import com.agent.video.service.GStreamerManager;

public class VideoStreamService {

    private final GStreamerManager gstreamerManager;

    public VideoStreamService(
            GStreamerManager gstreamerManager) {

        if (gstreamerManager == null) {
            throw new IllegalArgumentException(
                    "GStreamerManager не должен быть null"
            );
        }

        this.gstreamerManager = gstreamerManager;
    }

    public synchronized void start() {
        if (gstreamerManager.isRunning()) {
            AgentLog.info(
                    "Видеопоток уже запущен"
            );
            return;
        }

        gstreamerManager.start();

        AgentLog.success(
                "Видеопоток запущен"
        );
    }

    public synchronized void stop() {
        if (!gstreamerManager.isRunning()) {
            AgentLog.info(
                    "Видеопоток уже остановлен"
            );
            return;
        }

        gstreamerManager.stop();

        if (!gstreamerManager.isRunning()) {
            AgentLog.success(
                    "Видеопоток остановлен"
            );
        }
    }

    public synchronized boolean isRunning() {
        return gstreamerManager.isRunning();
    }
}