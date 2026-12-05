package com.agent.identity;

import java.util.Optional;

public final class DeviceCredentialStore {

    private static final int MAX_CREDENTIAL_LENGTH = 256;

    private volatile String credential;

    public Optional<String> load() {
        return Optional.ofNullable(credential);
    }

    public void save(String credential) {
        if (credential == null || credential.isBlank()) {
            throw new IllegalArgumentException(
                    "Device credential не должен быть пустым"
            );
        }

        String normalized = credential.strip();

        if (normalized.length() > MAX_CREDENTIAL_LENGTH) {
            throw new IllegalArgumentException(
                    "Device credential имеет недопустимую длину"
            );
        }

        this.credential = normalized;
    }
}