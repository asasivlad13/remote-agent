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

    public synchronized void start() throws Exception {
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
        try {
            if (!gstreamerManager.isRunning()) {
                AgentLog.info(
                        "Видеопоток уже остановлен"
                );
                return;
            }

            gstreamerManager.stop();

            AgentLog.success(
                    "Видеопоток остановлен"
            );

        } catch (Exception e) {
            AgentLog.error(
                    "Ошибка остановки видеопотока: "
                            + safeMessage(e),
                    e
            );
        }
    }

    public synchronized boolean isRunning() {
        return gstreamerManager.isRunning();
    }

    private String safeMessage(Exception exception) {
        String message = exception.getMessage();

        return message == null || message.isBlank()
                ? exception.getClass().getSimpleName()
                : message;
    }
}