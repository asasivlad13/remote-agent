package com.agent.auth.service;

import com.agent.auth.model.AgentAuthCredential;
import com.agent.identity.DeviceCredentialStore;
import com.agent.logging.AgentLog;

import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;

public class DeviceCredentialProvisioningService {

    private final AgentAuthCredential authCredential;
    private final DeviceCredentialClient credentialClient;
    private final DeviceCredentialStore credentialStore;

    private final AtomicBoolean provisioningStarted =
            new AtomicBoolean(false);

    public DeviceCredentialProvisioningService(
            AgentAuthCredential authCredential,
            DeviceCredentialClient credentialClient,
            DeviceCredentialStore credentialStore
    ) {
        if (authCredential == null) {
            throw new IllegalArgumentException(
                    "Учётные данные агента не должны быть null"
            );
        }

        if (credentialClient == null) {
            throw new IllegalArgumentException(
                    "DeviceCredentialClient не должен быть null"
            );
        }

        if (credentialStore == null) {
            throw new IllegalArgumentException(
                    "DeviceCredentialStore не должен быть null"
            );
        }

        this.authCredential =
                authCredential;

        this.credentialClient =
                credentialClient;

        this.credentialStore =
                credentialStore;
    }

    public void handleRegistered(
            long pcId
    ) {
        if (pcId <= 0) {
            throw new IllegalArgumentException(
                    "PC id должен быть больше нуля"
            );
        }

        /*
         * Установка, уже использующая device credential,
         * не нуждается в повторной выдаче секрета.
         */
        if (authCredential.isDeviceCredential()) {
            return;
        }

        /*
         * Один WebSocket-сеанс не должен несколько раз
         * выпускать или ротировать один credential при
         * повторном status=registered.
         */
        if (!provisioningStarted.compareAndSet(
                false,
                true
        )) {
            AgentLog.warn(
                    "Получено повторное подтверждение регистрации, "
                            + "повторная выдача device credential пропущена"
            );
            return;
        }

        try {
            provisionCredential(
                    pcId
            );

        } catch (RuntimeException e) {
            /*
             * Если provisioning завершился ошибкой,
             * повторное серверное подтверждение сможет
             * инициировать ещё одну попытку.
             */
            provisioningStarted.set(
                    false
            );

            throw e;
        }
    }

    private void provisionCredential(
            long pcId
    ) {
        String legacyJwt =
                authCredential.getValue();

        Optional<String> issuedCredential =
                credentialClient
                        .issueCredential(
                                pcId,
                                legacyJwt
                        );

        String credential;

        if (issuedCredential.isPresent()) {
            credential =
                    issuedCredential.get();

            AgentLog.success(
                    "Device credential успешно выдан сервером"
            );

        } else {
            /*
             * Сервер уже хранит hash credential,
             * но локального raw secret у этой установки нет.
             *
             * Восстановить исходный secret из hash нельзя,
             * поэтому выполняется rotation.
             */
            AgentLog.warn(
                    "Device credential уже существует на сервере, "
                            + "выполняется rotation для восстановления локального секрета"
            );

            credential =
                    credentialClient
                            .rotateCredential(
                                    pcId,
                                    legacyJwt
                            );

            AgentLog.success(
                    "Device credential успешно заменён сервером"
            );
        }

        credentialStore.save(
                credential
        );

        AgentLog.success(
                "Device credential сохранён локально для следующих запусков агента"
        );
    }
}