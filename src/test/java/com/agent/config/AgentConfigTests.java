package com.agent.config;

import com.agent.exception.AgentConfigurationException;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class AgentConfigTests {

    @Test
    void preservesLocalDevelopmentDefaults() {
        AgentConfig config = AgentConfig.load(Map.of());

        assertEquals("http://127.0.0.1:8080", config.getApiUrl());
        assertEquals("ws://127.0.0.1:8080/ws/agent", config.getWsUrl());
        assertEquals("http://127.0.0.1:8443", config.getVideoPublicUrl());
        assertEquals(8443, config.getGstreamerWebrtcPort());
    }

    @Test
    void usesLanServerWithoutChangingLocalVideoSignalling() {
        AgentConfig config = AgentConfig.load(Map.of(
                "REMODESK_BACKEND_URL", "http://192.168.50.22:8080",
                "COMPUTERNAME", "Test-PC",
                "GST_LAUNCH_PATH", "C:/runtime/gst-launch-1.0.exe"
        ));

        assertEquals("http://192.168.50.22:8080", config.getApiUrl());
        assertEquals("ws://192.168.50.22:8080/ws/agent", config.getWsUrl());
        assertEquals("http://127.0.0.1:8443", config.getVideoPublicUrl());
        assertEquals("Test-PC", config.getPcName());
        assertEquals("C:/runtime/gst-launch-1.0.exe", config.getGstLaunchPath());
    }

    @Test
    void derivesSecureWebSocketFromHttpsAddress() {
        AgentConfig config = AgentConfig.load(Map.of(
                "REMODESK_BACKEND_URL", "https://api.remodesk.example:8443/"
        ));

        assertEquals("https://api.remodesk.example:8443", config.getApiUrl());
        assertEquals("wss://api.remodesk.example:8443/ws/agent", config.getWsUrl());
        assertEquals("http://127.0.0.1:8443", config.getVideoPublicUrl());
    }

    @Test
    void supportsIpv6Loopback() {
        AgentConfig config = AgentConfig.load(Map.of(
                "REMODESK_BACKEND_URL", "http://[::1]:8080"
        ));

        assertEquals("http://[::1]:8080", config.getApiUrl());
        assertEquals("ws://[::1]:8080/ws/agent", config.getWsUrl());
    }

    @Test
    void rejectsInvalidOverridesInsteadOfSilentlyUsingLocalhost() {
        for (String value : new String[] {
                "",
                "ftp://api.remodesk.example",
                "http://api.remodesk.example",
                "http://203.0.113.10:8080",
                "https://user:pass@api.remodesk.example",
                "https://api.remodesk.example/auth",
                "https://api.remodesk.example?token=1",
                "https://api.remodesk.example#fragment",
                "https://api.remodesk.example:0"
        }) {
            assertThrows(AgentConfigurationException.class,
                    () -> AgentConfig.load(Map.of("REMODESK_BACKEND_URL", value)),
                    value);
        }
    }
}
