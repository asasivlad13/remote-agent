package com.agent.config;

import com.agent.exception.AgentConfigurationException;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Properties;
import java.util.UUID;

public class AgentConfig {

    private final String wsUrl;
    private final String apiUrl;
    private final String authUrl;
    private final String pcName;
    private final String username;
    private final String password;

    private final boolean videoEnabled;
    private final String videoPublicUrl;
    private final String videoStreamBaseName;

    private final String gstLaunchPath;
    private final int gstreamerWebrtcPort;
    private final int gstreamerWidth;
    private final int gstreamerHeight;
    private final int gstreamerFps;

    private AgentConfig(Properties properties) {
        this.wsUrl =
                getRequiredProperty(
                        properties,
                        "server.ws.url"
                );

        this.apiUrl =
                getRequiredProperty(
                        properties,
                        "server.api.url"
                );

        this.authUrl =
                getRequiredProperty(
                        properties,
                        "server.auth.url"
                );

        this.pcName =
                getRequiredProperty(
                        properties,
                        "pc.name"
                );

        this.username =
                getRequiredProperty(
                        properties,
                        "auth.username"
                );

        this.password =
                getRequiredProperty(
                        properties,
                        "auth.password"
                );

        this.videoEnabled =
                Boolean.parseBoolean(
                        properties.getProperty(
                                "video.enabled",
                                "true"
                        )
                );

        this.videoPublicUrl =
                properties.getProperty(
                        "video.public.url",
                        "http://127.0.0.1:8443"
                );

        this.videoStreamBaseName =
                properties.getProperty(
                                "video.stream.name",
                                "desktop"
                        )
                        .trim();

        this.gstLaunchPath =
                properties.getProperty(
                        "gst.launch.path",
                        "C:/gstreamer/1.0/msvc_x86_64/bin/gst-launch-1.0.exe"
                );

        this.gstreamerWebrtcPort =
                getPositiveIntProperty(
                        properties,
                        "gstreamer.webrtc.port",
                        8443
                );

        this.gstreamerWidth =
                getPositiveIntProperty(
                        properties,
                        "gstreamer.width",
                        1280
                );

        this.gstreamerHeight =
                getPositiveIntProperty(
                        properties,
                        "gstreamer.height",
                        720
                );

        this.gstreamerFps =
                getPositiveIntProperty(
                        properties,
                        "gstreamer.fps",
                        30
                );
    }

    public static AgentConfig load() {
        Properties properties =
                new Properties();

        try (InputStream input =
                     AgentConfig.class
                             .getClassLoader()
                             .getResourceAsStream(
                                     "config.properties"
                             )) {

            if (input == null) {
                throw new AgentConfigurationException(
                        "Файл config.properties не найден"
                );
            }

            properties.load(
                    new InputStreamReader(
                            input,
                            StandardCharsets.UTF_8
                    )
            );

            return new AgentConfig(
                    properties
            );

        } catch (AgentConfigurationException e) {
            throw e;

        } catch (IOException e) {
            throw new AgentConfigurationException(
                    "Не удалось загрузить config.properties",
                    e
            );
        }
    }

    private static String getRequiredProperty(
            Properties properties,
            String propertyName) {

        String value =
                properties.getProperty(
                        propertyName
                );

        if (value == null
                || value.isBlank()) {

            throw new AgentConfigurationException(
                    "Не указан обязательный параметр конфигурации: "
                            + propertyName
            );
        }

        return value.trim();
    }

    private static int getPositiveIntProperty(
            Properties properties,
            String propertyName,
            int defaultValue) {

        String rawValue =
                properties.getProperty(
                        propertyName,
                        String.valueOf(defaultValue)
                );

        try {
            int value =
                    Integer.parseInt(
                            rawValue
                    );

            if (value <= 0) {
                throw new AgentConfigurationException(
                        "Параметр "
                                + propertyName
                                + " должен быть больше нуля"
                );
            }

            return value;

        } catch (NumberFormatException e) {
            throw new AgentConfigurationException(
                    "Параметр "
                            + propertyName
                            + " должен содержать целое число: "
                            + rawValue,
                    e
            );
        }
    }

    public String getWsUrl() {
        return wsUrl;
    }

    public String getApiUrl() {
        return apiUrl;
    }

    public String getAuthUrl() {
        return authUrl;
    }

    public String getPcName() {
        return pcName;
    }

    public String getUsername() {
        return username;
    }

    public String getPassword() {
        return password;
    }

    public boolean isVideoEnabled() {
        return videoEnabled;
    }

    public String getVideoPublicUrl() {
        return videoPublicUrl;
    }

    /*
     * Имя видеопотока связано со стабильным
     * installationId, а не с сетевым интерфейсом.
     */
    public String getVideoStreamName(
            UUID installationId) {

        if (installationId == null) {
            throw new IllegalArgumentException(
                    "Installation id не должен быть null"
            );
        }

        String installationSafe =
                installationId
                        .toString()
                        .replace("-", "")
                        .toLowerCase();

        return videoStreamBaseName
                + "_"
                + installationSafe;
    }

    public String getGstLaunchPath() {
        return gstLaunchPath;
    }

    public int getGstreamerWebrtcPort() {
        return gstreamerWebrtcPort;
    }

    public int getGstreamerWidth() {
        return gstreamerWidth;
    }

    public int getGstreamerHeight() {
        return gstreamerHeight;
    }

    public int getGstreamerFps() {
        return gstreamerFps;
    }
}