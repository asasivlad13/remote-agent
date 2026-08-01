package com.agent.network.client;

import com.agent.control.service.CommandDispatcher;
import com.agent.control.service.FileCommandService;
import com.agent.control.service.FileProgressSender;
import com.agent.control.service.KeyboardControlService;
import com.agent.control.service.MouseControlService;
import com.agent.control.service.PowerControlService;
import com.agent.file.service.FileDownloadManager;
import com.agent.file.service.FileProgressService;
import com.agent.file.service.FileTransferManager;
import com.agent.file.service.RemoteFileBrowserService;
import com.agent.gamepad.service.VirtualGamepadService;
import com.agent.network.service.AgentRegistrationService;
import com.agent.network.service.HeartbeatService;
import com.agent.ui.service.NotificationService;
import com.agent.video.VideoStreamService;
import com.agent.video.dto.ScreenInfo;
import com.agent.websocket.AgentMessageHandler;
import org.java_websocket.client.WebSocketClient;
import org.java_websocket.handshake.ServerHandshake;

import java.awt.Robot;
import java.net.URI;

public class AgentWebSocketClient extends WebSocketClient {

    private final String pcName;
    private final String macAddress;
    private final String token;
    private final String webrtcUrl;
    private final String streamName;

    private final VideoStreamService videoStreamService;

    private final NotificationService notificationService;
    private final FileDownloadManager fileDownloadManager;
    private final FileTransferManager fileTransferManager;
    private final VirtualGamepadService virtualGamepadService;

    private Robot robot;
    private ScreenInfo screenInfo;

    private MouseControlService mouseControlService;
    private KeyboardControlService keyboardControlService;
    private PowerControlService powerControlService;

    private AgentRegistrationService registrationService;
    private HeartbeatService heartbeatService;

    private FileProgressService fileProgressService;
    private FileCommandService fileCommandService;
    private RemoteFileBrowserService remoteFileBrowserService;

    private CommandDispatcher commandDispatcher;
    private AgentMessageHandler messageHandler;

    public AgentWebSocketClient(String serverUrl,
                                String pcName,
                                String macAddress,
                                String token,
                                String webrtcUrl,
                                String streamName,
                                VideoStreamService videoStreamService) {
        super(URI.create(serverUrl));

        this.pcName = pcName;
        this.macAddress = macAddress;
        this.token = token;
        this.webrtcUrl = webrtcUrl;
        this.streamName = streamName;
        this.videoStreamService = videoStreamService;

        this.notificationService = new NotificationService();
        this.fileDownloadManager = new FileDownloadManager(0);
        this.fileTransferManager = new FileTransferManager();
        this.virtualGamepadService = new VirtualGamepadService();
    }

    @Override
    public void onOpen(ServerHandshake handshake) {
        System.out.println("✓ Connected to WebSocket server");

        try {
            initializeInputServices();
            initializeRegistration();
            initializeHeartbeat();
            initializeFileServices();
            initializeCommandDispatcher();
            initializeMessageHandler();

            System.out.println(
                    "✓ Agent WebSocket services initialized"
            );

        } catch (Exception e) {
            System.err.println(
                    "✗ Failed to initialize WebSocket services: "
                            + e.getMessage()
            );
            e.printStackTrace();
        }
    }

    @Override
    public void onMessage(String message) {
        if (messageHandler == null) {
            System.err.println(
                    "✗ Message handler is not initialized"
            );
            return;
        }

        messageHandler.handle(message);
    }

    @Override
    public void onClose(int code,
                        String reason,
                        boolean remote) {
        System.out.println(
                "✗ WebSocket connection closed: " + reason
        );

        if (heartbeatService != null) {
            heartbeatService.stop();
        }

        virtualGamepadService.shutdown();
    }

    @Override
    public void onError(Exception ex) {
        System.err.println(
                "✗ WebSocket error: " + ex.getMessage()
        );
        ex.printStackTrace();
    }

    private void initializeInputServices() throws Exception {
        robot = new Robot();
        screenInfo = ScreenInfo.detect();

        mouseControlService = new MouseControlService(
                robot,
                screenInfo
        );

        keyboardControlService =
                new KeyboardControlService(robot);

        powerControlService =
                new PowerControlService(videoStreamService);

        System.out.println("✓ Robot initialized");
        System.out.println(
                "✓ Screen info detected: " + screenInfo
        );
    }

    private void initializeRegistration() {
        registrationService =
                new AgentRegistrationService(this);

        registrationService.sendRegistration(
                pcName,
                macAddress,
                token,
                webrtcUrl,
                streamName,
                screenInfo
        );
    }

    private void initializeHeartbeat() {
        heartbeatService = new HeartbeatService(this);
        heartbeatService.start();
    }

    private void initializeFileServices() {
        remoteFileBrowserService =
                new RemoteFileBrowserService(this);

        fileProgressService =
                new FileProgressService(this);

        FileProgressSender progressSender =
                new FileProgressSender() {
                    @Override
                    public void sendFileProgress(
                            String fileId,
                            String fileName,
                            long downloadedBytes,
                            long totalBytes,
                            int percent) {
                        fileProgressService.sendFileProgress(
                                pcName,
                                macAddress,
                                fileId,
                                fileName,
                                downloadedBytes,
                                totalBytes,
                                percent
                        );
                    }

                    @Override
                    public void sendFileDownloadComplete(
                            String fileId,
                            String fileName) {
                        fileProgressService
                                .sendFileDownloadComplete(
                                        pcName,
                                        macAddress,
                                        fileId,
                                        fileName
                                );
                    }
                };

        fileCommandService = new FileCommandService(
                fileTransferManager,
                fileDownloadManager,
                progressSender
        );
    }

    private void initializeCommandDispatcher() {
        commandDispatcher = new CommandDispatcher(
                mouseControlService,
                keyboardControlService,
                powerControlService,
                fileCommandService,
                virtualGamepadService
        );
    }

    private void initializeMessageHandler() {
        messageHandler = new AgentMessageHandler(
                commandDispatcher,
                remoteFileBrowserService,
                notificationService
        );
    }
}