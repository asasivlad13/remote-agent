package com.agent.app;

import com.agent.auth.model.AgentAuthCredential;
import com.agent.auth.service.DeviceCredentialClient;
import com.agent.auth.service.DeviceCredentialProvisioningService;
import com.agent.control.service.CommandDispatcher;
import com.agent.control.service.FileCommandService;
import com.agent.control.service.FileProgressSender;
import com.agent.control.service.KeyboardControlService;
import com.agent.control.service.MouseControlService;
import com.agent.control.service.PowerControlService;
import com.agent.exception.AgentInitializationException;
import com.agent.file.service.FileDownloadManager;
import com.agent.file.service.FileProgressService;
import com.agent.file.service.FileTransferManager;
import com.agent.file.service.RemoteFileBrowserService;
import com.agent.gamepad.service.VirtualGamepadService;
import com.agent.identity.DeviceCredentialStore;
import com.agent.logging.AgentLog;
import com.agent.network.service.AgentRegistrationService;
import com.agent.network.service.HeartbeatService;
import com.agent.ui.service.NotificationService;
import com.agent.video.VideoStreamService;
import com.agent.video.dto.ScreenInfo;
import com.agent.websocket.AgentMessageHandler;
import org.java_websocket.client.WebSocketClient;

import java.awt.Robot;
import java.util.UUID;

public class AgentRuntimeFactory {

    private final String apiUrl;
    private volatile String pcName;
    private final UUID installationId;
    private final String macAddress;
    private final AgentAuthCredential authCredential;
    private final DeviceCredentialStore credentialStore;
    private final String webrtcUrl;
    private final String streamName;
    private final VideoStreamService videoStreamService;

    public AgentRuntimeFactory(
            String apiUrl,
            String pcName,
            UUID installationId,
            String macAddress,
            AgentAuthCredential authCredential,
            DeviceCredentialStore credentialStore,
            String webrtcUrl,
            String streamName,
            VideoStreamService videoStreamService
    ) {
        this.apiUrl =
                apiUrl;

        this.pcName =
                pcName;

        this.installationId =
                installationId;

        this.macAddress =
                macAddress;

        this.authCredential =
                authCredential;

        this.credentialStore = credentialStore;

        this.webrtcUrl =
                webrtcUrl;

        this.streamName =
                streamName;

        this.videoStreamService =
                videoStreamService;
    }

    public void updatePcName(String pcName) {
        this.pcName = pcName;
    }

    public AgentRuntimeContext create(
            WebSocketClient client
    ) {
        try {
            AgentLog.info(
                    "Начата инициализация рабочего окружения агента"
            );

            Robot robot =
                    new Robot();

            ScreenInfo screenInfo =
                    ScreenInfo.detect();

            AgentLog.success(
                    "Сервис управления вводом инициализирован"
            );

            AgentLog.info(
                    "Параметры экрана определены: "
                            + screenInfo
            );

            MouseControlService mouseControlService =
                    new MouseControlService(
                            robot,
                            screenInfo
                    );

            KeyboardControlService keyboardControlService =
                    new KeyboardControlService(
                            robot
                    );

            PowerControlService powerControlService =
                    new PowerControlService(
                            videoStreamService
                    );

            FileDownloadManager fileDownloadManager =
                    new FileDownloadManager(
                            0
                    );

            FileTransferManager fileTransferManager =
                    new FileTransferManager();

            FileProgressService fileProgressService =
                    new FileProgressService(
                            client
                    );

            FileProgressSender progressSender =
                    createFileProgressSender(
                            fileProgressService
                    );

            FileCommandService fileCommandService =
                    new FileCommandService(
                            fileTransferManager,
                            fileDownloadManager,
                            progressSender
                    );

            RemoteFileBrowserService remoteFileBrowserService =
                    new RemoteFileBrowserService(
                            client
                    );

            VirtualGamepadService virtualGamepadService =
                    new VirtualGamepadService();

            CommandDispatcher commandDispatcher =
                    new CommandDispatcher(
                            mouseControlService,
                            keyboardControlService,
                            powerControlService,
                            fileCommandService,
                            virtualGamepadService
                    );

            NotificationService notificationService =
                    new NotificationService();

            DeviceCredentialProvisioningService
                    deviceCredentialProvisioningService =
                    new DeviceCredentialProvisioningService(
                            authCredential,
                            new DeviceCredentialClient(
                                    apiUrl
                            ),
                            credentialStore
                    );

            AgentMessageHandler messageHandler =
                    new AgentMessageHandler(
                            commandDispatcher,
                            remoteFileBrowserService,
                            notificationService,
                            deviceCredentialProvisioningService
                    );

            // Видеопоток запускается только после подтверждения регистрации
            // в AgentWebSocketClient.onMessage().

            AgentRegistrationService registrationService =
                    new AgentRegistrationService(
                            client
                    );

            registrationService.sendRegistration(
                    pcName,
                    installationId,
                    macAddress,
                    authCredential,
                    webrtcUrl,
                    streamName,
                    screenInfo
            );

            HeartbeatService heartbeatService =
                    new HeartbeatService(
                            client
                    );

            heartbeatService.start();

            AgentLog.success(
                    "Рабочее окружение агента собрано"
            );

            return new AgentRuntimeContext(
                    screenInfo,
                    messageHandler,
                    heartbeatService,
                    virtualGamepadService,
                    videoStreamService
            );

        } catch (AgentInitializationException e) {
            throw e;

        } catch (Exception e) {
            throw new AgentInitializationException(
                    "Не удалось инициализировать рабочее окружение агента",
                    e
            );
        }
    }

    private FileProgressSender createFileProgressSender(
            FileProgressService fileProgressService
    ) {
        return new FileProgressSender() {

            @Override
            public void sendFileProgress(
                    String fileId,
                    String fileName,
                    long downloadedBytes,
                    long totalBytes,
                    int percent
            ) {
                fileProgressService
                        .sendFileProgress(
                                pcName,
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
                    String fileName
            ) {
                fileProgressService
                        .sendFileDownloadComplete(
                                pcName,
                                fileId,
                                fileName
                        );
            }
        };
    }
}
