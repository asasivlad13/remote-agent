package com.agent.config;

import com.agent.exception.AgentConfigurationException;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.UUID;

public class AgentConfig {

    private final String wsUrl;
    private final String apiUrl;
    private final String pcName;

    private final boolean videoEnabled;
    private final String videoPublicUrl;
    private final String videoStreamBaseName;

    private final String gstLaunchPath;
    private final int gstreamerWebrtcPort;
    private final int gstreamerWidth;
    private final int gstreamerHeight;
    private final int gstreamerFps;

    private AgentConfig(Properties properties, Map<String, String> environment) {
        String configuredUrl = environment.get("REMODESK_BACKEND_URL");
        this.apiUrl = normalizeBackendUrl(configuredUrl == null
                ? getRequiredProperty(properties, "server.api.url")
                : configuredUrl);
        this.wsUrl = (apiUrl.startsWith("https://") ? "wss://" : "ws://")
                + apiUrl.substring(apiUrl.indexOf("://") + 3) + "/ws/agent";


this.pcName = environment.getOrDefault("COMPUTERNAME", "Windows-PC");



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
                environment.getOrDefault(
                        "GST_LAUNCH_PATH",
                        properties.getProperty(
                                "gst.launch.path",
                                "gst-launch-1.0.exe"
                        )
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
        return load(System.getenv());
    }

    static AgentConfig load(Map<String, String> environment) {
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

            return new AgentConfig(properties, environment);

        } catch (AgentConfigurationException e) {
            throw e;

        } catch (IOException e) {
            throw new AgentConfigurationException(
                    "Не удалось загрузить config.properties",
                    e
            );
        }
    }

    private static String normalizeBackendUrl(String value) {
        URI uri;
        try {
            uri = URI.create(value.trim());
        } catch (IllegalArgumentException ex) {
            throw new AgentConfigurationException("Некорректный адрес сервера", ex);
        }

        String scheme = uri.getScheme();
        String path = uri.getRawPath();
        if (!("http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme))
                || uri.getHost() == null
                || uri.getRawUserInfo() != null
                || uri.getRawQuery() != null
                || uri.getRawFragment() != null
                || uri.getPort() == 0 || uri.getPort() > 65535
                || !("".equals(path) || "/".equals(path))) {
            throw new AgentConfigurationException("Некорректный адрес сервера");
        }

        if ("http".equalsIgnoreCase(scheme) && !isLocalHttpHost(uri.getHost())) {
            throw new AgentConfigurationException("Для нелокального сервера требуется HTTPS");
        }

        return scheme.toLowerCase(Locale.ROOT) + "://" + uri.getRawAuthority();
    }

    private static boolean isLocalHttpHost(String host) {
        if ("localhost".equalsIgnoreCase(host)) {
            return true;
        }

        if (!host.contains(":") && !host.matches("[0-9.]+")) {
            return false;
        }

        try {
            InetAddress address = InetAddress.getByName(host);
            return address.isLoopbackAddress()
                    || (address instanceof Inet4Address && address.isSiteLocalAddress())
                    || (address instanceof Inet6Address && (address.getAddress()[0] & 0xFE) == 0xFC);
        } catch (UnknownHostException ex) {
            return false;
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


public String getPcName() {
        return pcName;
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