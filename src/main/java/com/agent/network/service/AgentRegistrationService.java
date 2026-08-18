package com.agent.network.service;

import com.agent.logging.AgentLog;
import com.agent.video.dto.ScreenInfo;
import com.agent.websocket.AgentMessageTypes;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.java_websocket.client.WebSocketClient;

import java.awt.Dimension;
import java.awt.Toolkit;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public class AgentRegistrationService {

    private final WebSocketClient client;
    private final ObjectMapper mapper;

    public AgentRegistrationService(
            WebSocketClient client) {

        this(
                client,
                new ObjectMapper()
        );
    }

    public AgentRegistrationService(
            WebSocketClient client,
            ObjectMapper mapper) {

        this.client = client;
        this.mapper = mapper;
    }

    public void sendRegistration(
            String pcName,
            UUID installationId,
            String macAddress,
            String token,
            String webrtcUrl,
            String streamName,
            ScreenInfo screenInfo) {

        try {
            Map<String, Object> message =
                    new HashMap<>();

            message.put(
                    "type",
                    AgentMessageTypes.REGISTER
            );

            message.put(
                    "pcName",
                    pcName
            );

            message.put(
                    "installationId",
                    installationId.toString()
            );

            message.put(
                    "mac",
                    macAddress
            );

            message.put(
                    "token",
                    token
            );

            addScreenInfo(
                    message,
                    screenInfo
            );

            message.put(
                    "webrtcUrl",
                    webrtcUrl
            );

            message.put(
                    "streamName",
                    streamName
            );

            String json =
                    mapper.writeValueAsString(
                            message
                    );

            client.send(json);

            AgentLog.success(
                    "Регистрация агента отправлена: "
                            + pcName
                            + " (installationId="
                            + installationId
                            + ", mac="
                            + macAddress
                            + ")"
            );

            AgentLog.info(
                    "Физическое разрешение экрана: "
                            + message.get("screenWidth")
                            + "x"
                            + message.get("screenHeight")
            );

            AgentLog.info(
                    "WebRTC URL: "
                            + webrtcUrl
            );

            AgentLog.info(
                    "Имя видеопотока: "
                            + streamName
            );

        } catch (Exception e) {
            AgentLog.error(
                    "Ошибка отправки регистрации агента: "
                            + safeMessage(e),
                    e
            );
        }
    }

    private void addScreenInfo(
            Map<String, Object> message,
            ScreenInfo screenInfo) {

        if (screenInfo != null) {
            message.put(
                    "screenWidth",
                    screenInfo.getPhysicalWidth()
            );

            message.put(
                    "screenHeight",
                    screenInfo.getPhysicalHeight()
            );

            message.put(
                    "scaleX",
                    screenInfo.getScaleX()
            );

            message.put(
                    "scaleY",
                    screenInfo.getScaleY()
            );

            return;
        }

        Dimension screenSize =
                Toolkit.getDefaultToolkit()
                        .getScreenSize();

        message.put(
                "screenWidth",
                screenSize.width
        );

        message.put(
                "screenHeight",
                screenSize.height
        );

        message.put(
                "scaleX",
                1.0
        );

        message.put(
                "scaleY",
                1.0
        );
    }

    private String safeMessage(
            Exception exception) {

        String message =
                exception.getMessage();

        return message == null || message.isBlank()
                ? exception.getClass().getSimpleName()
                : message;
    }
}