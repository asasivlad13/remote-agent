package com.agent.network.service;

import com.agent.auth.model.AgentAuthCredential;
import com.agent.logging.AgentLog;
import com.agent.video.dto.ScreenInfo;
import com.agent.websocket.AgentMessageTypes;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.java_websocket.client.WebSocketClient;

import java.awt.Dimension;
import java.awt.Toolkit;
import java.net.InetAddress;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public class AgentRegistrationService {

    /*
     * Временно соответствует версии Maven-проекта.
     *
     * Позже при сборке полноценного приложения версия
     * будет поступать из единого build metadata.
     */
    private static final String AGENT_VERSION =
            "1.0-SNAPSHOT";

    /*
     * Версия собственного протокола взаимодействия
     * agent <-> backend.
     *
     * Это не версия Java, HTTP или WebSocket.
     */
    private static final int PROTOCOL_VERSION =
            1;

    private final WebSocketClient client;
    private final ObjectMapper mapper;

    public AgentRegistrationService(
            WebSocketClient client
    ) {
        this(
                client,
                new ObjectMapper()
        );
    }

    public AgentRegistrationService(
            WebSocketClient client,
            ObjectMapper mapper
    ) {
        this.client =
                client;

        this.mapper =
                mapper;
    }

    public void sendRegistration(
            String pcName,
            UUID installationId,
            String macAddress,
            AgentAuthCredential authCredential,
            String webrtcUrl,
            String streamName,
            ScreenInfo screenInfo
    ) {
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

            /*
             * MAC является optional metadata.
             *
             * Если подходящий сетевой интерфейс
             * не найден, поле вообще не отправляется.
             */
            if (macAddress != null
                    && !macAddress.isBlank()) {

                message.put(
                        "mac",
                        macAddress.strip()
                );
            }

            addAuthentication(
                    message,
                    authCredential
            );

            message.put(
                    "deviceName",
                    resolveDeviceName()
            );

            message.put(
                    "osName",
                    readSystemProperty(
                            "os.name"
                    )
            );

            message.put(
                    "osVersion",
                    readSystemProperty(
                            "os.version"
                    )
            );

            message.put(
                    "agentVersion",
                    AGENT_VERSION
            );

            message.put(
                    "protocolVersion",
                    PROTOCOL_VERSION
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

            client.send(
                    json
            );

            AgentLog.success(
                    "Регистрация агента отправлена: "
                            + pcName
                            + " (installationId="
                            + installationId
                            + ", mac="
                            + (
                            message.containsKey("mac")
                                    ? message.get("mac")
                                    : "не передан"
                    )
                            + ")"
            );

            AgentLog.info(
                    "Устройство: "
                            + message.get("deviceName")
                            + ", ОС: "
                            + message.get("osName")
                            + " "
                            + message.get("osVersion")
            );

            AgentLog.info(
                    "Версия агента: "
                            + AGENT_VERSION
                            + ", версия протокола: "
                            + PROTOCOL_VERSION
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

    private void addAuthentication(
            Map<String, Object> message,
            AgentAuthCredential authCredential
    ) {
        if (authCredential == null) {
            throw new IllegalArgumentException(
                    "Учётные данные агента не должны быть null"
            );
        }

        switch (authCredential.getMode()) {
            case LEGACY_JWT ->
                    message.put(
                            "token",
                            authCredential.getValue()
                    );

            case DEVICE_CREDENTIAL ->
                    message.put(
                            "deviceCredential",
                            authCredential.getValue()
                    );
        }
    }

    private String resolveDeviceName() {
        String computerName =
                System.getenv(
                        "COMPUTERNAME"
                );

        if (computerName != null
                && !computerName.isBlank()) {

            return computerName.strip();
        }

        try {
            String hostName =
                    InetAddress
                            .getLocalHost()
                            .getHostName();

            if (hostName != null
                    && !hostName.isBlank()) {

                return hostName.strip();
            }

        } catch (Exception e) {
            AgentLog.warn(
                    "Не удалось определить системное имя устройства: "
                            + safeMessage(e)
            );
        }

        return "unknown-device";
    }

    private String readSystemProperty(
            String propertyName
    ) {
        String value =
                System.getProperty(
                        propertyName
                );

        if (value == null
                || value.isBlank()) {

            return "unknown";
        }

        return value.strip();
    }

    private void addScreenInfo(
            Map<String, Object> message,
            ScreenInfo screenInfo
    ) {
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
            Exception exception
    ) {
        String message =
                exception.getMessage();

        return message == null
                || message.isBlank()
                ? exception.getClass()
                .getSimpleName()
                : message;
    }
}