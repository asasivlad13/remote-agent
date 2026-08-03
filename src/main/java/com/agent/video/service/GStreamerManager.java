package com.agent.video.service;

import com.agent.process.GStreamerProcessManager;
import com.agent.video.GStreamerPipelineBuilder;

import java.io.IOException;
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

        this.gstLaunchPath = gstLaunchPath;
        this.webrtcPort = webrtcPort;
        this.streamName = streamName;
        this.width = width;
        this.height = height;
        this.fps = fps;
        this.pipelineBuilder = pipelineBuilder;
        this.processManager = processManager;
    }

    public void start() throws IOException {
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
    }

    public void stop() {
        processManager.stop();
    }

    public boolean isRunning() {
        return processManager.isRunning();
    }
}