package com.agent.video;

import com.agent.exception.VideoStreamException;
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
        try {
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

        } catch (VideoStreamException e) {
            throw e;

        } catch (Exception e) {
            throw new VideoStreamException(
                    "Не удалось запустить видеопоток",
                    e
            );
        }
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

        } catch (VideoStreamException e) {
            throw e;

        } catch (Exception e) {
            throw new VideoStreamException(
                    "Не удалось остановить видеопоток",
                    e
            );
        }
    }

    public synchronized boolean isRunning() {
        try {
            return gstreamerManager.isRunning();

        } catch (VideoStreamException e) {
            throw e;

        } catch (Exception e) {
            throw new VideoStreamException(
                    "Не удалось получить состояние видеопотока",
                    e
            );
        }
    }
}