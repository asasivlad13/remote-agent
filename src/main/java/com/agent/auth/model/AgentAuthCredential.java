package com.agent.auth.model;

public final class AgentAuthCredential {

    private record CredentialState(Mode mode, String value) {
    }

    private volatile CredentialState state;

    private AgentAuthCredential(Mode mode, String value) {
        if (mode == null) {
            throw new IllegalArgumentException(
                    "Режим авторизации агента не должен быть null"
            );
        }

        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(
                    "Учётные данные агента не должны быть пустыми"
            );
        }

        this.state = new CredentialState(mode, value.strip());
    }

    public static AgentAuthCredential legacyJwt(String token) {
        return new AgentAuthCredential(Mode.LEGACY_JWT, token);
    }

    public static AgentAuthCredential deviceCredential(String credential) {
        return new AgentAuthCredential(Mode.DEVICE_CREDENTIAL, credential);
    }

    public void switchToDeviceCredential(String credential) {
        if (credential == null || credential.isBlank()) {
            throw new IllegalArgumentException(
                    "Device credential не должен быть пустым"
            );
        }

        state = new CredentialState(
                Mode.DEVICE_CREDENTIAL,
                credential.strip()
        );
    }

    public AgentAuthCredential snapshot() {
        CredentialState current = state;
        return new AgentAuthCredential(current.mode(), current.value());
    }

    public Mode getMode() {
        return state.mode();
    }

    public String getValue() {
        return state.value();
    }

    public boolean isLegacyJwt() {
        return state.mode() == Mode.LEGACY_JWT;
    }

    public boolean isDeviceCredential() {
        return state.mode() == Mode.DEVICE_CREDENTIAL;
    }

    public enum Mode {
        LEGACY_JWT,
        DEVICE_CREDENTIAL
    }
}