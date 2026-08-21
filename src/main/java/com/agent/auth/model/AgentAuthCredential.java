package com.agent.auth.model;

public final class AgentAuthCredential {

    private final Mode mode;
    private final String value;

    private AgentAuthCredential(
            Mode mode,
            String value
    ) {
        if (mode == null) {
            throw new IllegalArgumentException(
                    "Режим авторизации агента не должен быть null"
            );
        }

        if (value == null
                || value.isBlank()) {

            throw new IllegalArgumentException(
                    "Учётные данные агента не должны быть пустыми"
            );
        }

        this.mode = mode;
        this.value = value.strip();
    }

    public static AgentAuthCredential legacyJwt(
            String token
    ) {
        return new AgentAuthCredential(
                Mode.LEGACY_JWT,
                token
        );
    }

    public static AgentAuthCredential deviceCredential(
            String credential
    ) {
        return new AgentAuthCredential(
                Mode.DEVICE_CREDENTIAL,
                credential
        );
    }

    public Mode getMode() {
        return mode;
    }

    public String getValue() {
        return value;
    }

    public boolean isLegacyJwt() {
        return mode == Mode.LEGACY_JWT;
    }

    public boolean isDeviceCredential() {
        return mode == Mode.DEVICE_CREDENTIAL;
    }

    public enum Mode {

        LEGACY_JWT,

        DEVICE_CREDENTIAL
    }
}