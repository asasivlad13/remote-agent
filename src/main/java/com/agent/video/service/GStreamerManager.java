package com.agent.video.service;

import com.agent.exception.VideoStreamException;
import com.agent.process.GStreamerProcessManager;
import com.agent.video.GStreamerPipelineBuilder;

import java.util.List;

public class GStreamerManager {

    private final String gstLaunchPath;
    private final int webrtcPort;
    private final String streamName;
    private final int width;
    private final int height;
    private final int fps;

    private final GStreamerPipelineBuilder pipelineBuilder;
    private final GStreamerProcessManager processManager;

    public GStreamerManager(
            String gstLaunchPath,
            int webrtcPort,
            String streamName,
            int width,
            int height,
            int fps) {

        this(
                gstLaunchPath,
                webrtcPort,
                streamName,
                width,
                height,
                fps,
                new GStreamerPipelineBuilder(),
                new GStreamerProcessManager()
        );
    }

    public GStreamerManager(
            String gstLaunchPath,
            int webrtcPort,
            String streamName,
            int width,
            int height,
            int fps,
            GStreamerPipelineBuilder pipelineBuilder,
            GStreamerProcessManager processManager) {

        if (gstLaunchPath == null
                || gstLaunchPath.isBlank()) {

            throw new IllegalArgumentException(
                    "Путь к GStreamer не должен быть пустым"
            );
        }

        if (streamName == null
                || streamName.isBlank()) {

            throw new IllegalArgumentException(
                    "Имя видеопотока не должно быть пустым"
            );
        }

        if (pipelineBuilder == null) {
            throw new IllegalArgumentException(
                    "GStreamerPipelineBuilder не должен быть null"
            );
        }

        if (processManager == null) {
            throw new IllegalArgumentException(
                    "GStreamerProcessManager не должен быть null"
            );
        }

        this.gstLaunchPath = gstLaunchPath;
        this.webrtcPort = webrtcPort;
        this.streamName = streamName;
        this.width = width;
        this.height = height;
        this.fps = fps;
        this.pipelineBuilder = pipelineBuilder;
        this.processManager = processManager;
    }

    public void start() {
        try {
            List<String> command =
                    pipelineBuilder.buildWebRtcPipeline(
                            gstLaunchPath,
                            webrtcPort,
                            streamName,
                            width,
                            height,
                            fps
                    );

            processManager.start(
                    command,
                    gstLaunchPath,
                    streamName
            );

        } catch (VideoStreamException e) {
            throw e;

        } catch (Exception e) {
            throw new VideoStreamException(
                    "Не удалось запустить GStreamer для потока "
                            + streamName,
                    e
            );
        }
    }

    public void stop() {
        try {
            processManager.stop();

        } catch (VideoStreamException e) {
            throw e;

        } catch (Exception e) {
            throw new VideoStreamException(
                    "Не удалось остановить GStreamer для потока "
                            + streamName,
                    e
            );
        }
    }

    public boolean isRunning() {
        try {
            return processManager.isRunning();

        } catch (Exception e) {
            throw new VideoStreamException(
                    "Не удалось определить состояние GStreamer",
                    e
            );
        }
    }
}