package com.agent.app;

import com.agent.auth.service.AuthClient;
import com.agent.config.AgentConfig;
import com.agent.network.client.AgentWebSocketClient;
import com.agent.network.service.MacAddressProvider;
import com.agent.video.VideoStreamService;
import com.agent.video.service.GStreamerManager;

public class AgentBootstrap {

    public void start() throws Exception {
        printHeader();

        AgentConfig config = AgentConfig.load();
        printConfig(config);

        String macAddress = resolveMacAddress();
        String token = authenticate(config);

        VideoStreamService videoStreamService =
                createVideoStreamService(config);

        startVideoIfEnabled(videoStreamService);

        AgentWebSocketClient client =
                createWebSocketClient(
                        config,
                        macAddress,
                        token,
                        videoStreamService
                );

        registerShutdownHook(
                client,
                videoStreamService
        );

        client.connect();

        System.out.println("✓ Agent started successfully");
        System.out.println("=========================================");
    }

    private String resolveMacAddress() {
        String macAddress =
                MacAddressProvider.getMacAddress();

        System.out.println(
                "✓ MAC Address: " + macAddress
        );

        return macAddress;
    }

    private String authenticate(AgentConfig config)
            throws Exception {

        String token =
                new AuthClient(config).getToken();

        System.out.println("✓ Token obtained");

        return token;
    }

    private VideoStreamService createVideoStreamService(
            AgentConfig config) {

        if (!config.isVideoEnabled()) {
            return null;
        }

        GStreamerManager gstreamerManager =
                new GStreamerManager(
                        config.getGstLaunchPath(),
                        config.getGstreamerHttpPort(),
                        config.getGstreamerWebrtcPort(),
                        config.getVideoStreamName(),
                        config.getGstreamerWidth(),
                        config.getGstreamerHeight(),
                        config.getGstreamerFps(),
                        config.isGstreamerRunWebServer(),
                        config.getGstreamerWebServerPort()
                );

        return new VideoStreamService(gstreamerManager);
    }

    private void startVideoIfEnabled(
            VideoStreamService videoStreamService)
            throws Exception {

        if (videoStreamService != null) {
            videoStreamService.start();
        }
    }

    private AgentWebSocketClient createWebSocketClient(
            AgentConfig config,
            String macAddress,
            String token,
            VideoStreamService videoStreamService) {

        return new AgentWebSocketClient(
                config.getWsUrl(),
                config.getPcName(),
                macAddress,
                token,
                config.getVideoPublicUrl(),
                config.getVideoStreamName(),
                videoStreamService
        );
    }

    private void registerShutdownHook(
            AgentWebSocketClient client,
            VideoStreamService videoStreamService) {

        Runtime.getRuntime().addShutdownHook(
                new Thread(() -> {
                    System.out.println(
                            "Завершение работы агента..."
                    );

                    try {
                        if (client.isOpen()) {
                            client.closeBlocking();
                        } else {
                            client.close();
                        }
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();

                    } catch (Exception e) {
                        System.err.println(
                                "Ошибка закрытия WebSocket: "
                                        + e.getMessage()
                        );
                    }

                    try {
                        if (videoStreamService != null
                                && videoStreamService.isRunning()) {
                            videoStreamService.stop();
                        }
                    } catch (Exception e) {
                        System.err.println(
                                "Ошибка остановки видеопотока: "
                                        + e.getMessage()
                        );
                    }

                    System.out.println(
                            "✓ Работа агента завершена"
                    );
                }, "agent-shutdown-hook")
        );
    }

    private void printHeader() {
        System.out.println(
                "========================================="
        );
        System.out.println(
                "     Remote PC Agent v2.0"
        );
        System.out.println(
                "========================================="
        );
    }

    private void printConfig(AgentConfig config) {
        System.out.println("✓ Config loaded");

        System.out.println(
                "  Server WS: "
                        + config.getWsUrl()
        );

        System.out.println(
                "  PC Name: "
                        + config.getPcName()
        );

        System.out.println(
                "  Video enabled: "
                        + config.isVideoEnabled()
        );

        System.out.println(
                "  Video public url: "
                        + config.getVideoPublicUrl()
        );

        System.out.println(
                "  Video stream name: "
                        + config.getVideoStreamName()
        );

        System.out.println(
                "  gst-launch path: "
                        + config.getGstLaunchPath()
        );

        System.out.println(
                "  GStreamer HTTP port: "
                        + config.getGstreamerHttpPort()
        );

        System.out.println(
                "  GStreamer WebRTC port: "
                        + config.getGstreamerWebrtcPort()
        );

        System.out.println(
                "  GStreamer resolution: "
                        + config.getGstreamerWidth()
                        + "x"
                        + config.getGstreamerHeight()
        );

        System.out.println(
                "  GStreamer FPS: "
                        + config.getGstreamerFps()
        );

        System.out.println(
                "  GStreamer run web server: "
                        + config.isGstreamerRunWebServer()
        );

        System.out.println(
                "  GStreamer web server port: "
                        + config.getGstreamerWebServerPort()
        );
    }
}