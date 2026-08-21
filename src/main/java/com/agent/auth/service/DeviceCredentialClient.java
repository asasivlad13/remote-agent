package com.agent.auth.service;

import com.agent.exception.AgentAuthenticationException;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.Optional;

public class DeviceCredentialClient {

    private static final int HTTP_OK = 200;
    private static final int HTTP_CONFLICT = 409;

    private static final int MAX_CREDENTIAL_LENGTH =
            256;

    private final String apiUrl;
    private final HttpClient httpClient;
    private final ObjectMapper mapper;

    public DeviceCredentialClient(
            String apiUrl
    ) {
        this(
                apiUrl,
                HttpClient.newHttpClient(),
                new ObjectMapper()
        );
    }

    public DeviceCredentialClient(
            String apiUrl,
            HttpClient httpClient,
            ObjectMapper mapper
    ) {
        if (apiUrl == null
                || apiUrl.isBlank()) {

            throw new IllegalArgumentException(
                    "URL API не должен быть пустым"
            );
        }

        if (httpClient == null) {
            throw new IllegalArgumentException(
                    "HttpClient не должен быть null"
            );
        }

        if (mapper == null) {
            throw new IllegalArgumentException(
                    "ObjectMapper не должен быть null"
            );
        }

        this.apiUrl =
                normalizeApiUrl(
                        apiUrl
                );

        this.httpClient =
                httpClient;

        this.mapper =
                mapper;
    }

    /*
     * Optional.empty() означает только один случай:
     * credential для этого Pc уже существует.
     *
     * Тогда provisioning-flow сможет выполнить rotation,
     * потому что старый raw secret сервер восстановить
     * из hash уже не способен.
     */
    public Optional<String> issueCredential(
            long pcId,
            String legacyJwt
    ) {
        validateArguments(
                pcId,
                legacyJwt
        );

        HttpResponse<String> response =
                sendPost(
                        buildEndpoint(
                                pcId,
                                false
                        ),
                        legacyJwt
                );

        if (response.statusCode()
                == HTTP_OK) {

            return Optional.of(
                    extractCredential(
                            response.body()
                    )
            );
        }

        if (response.statusCode()
                == HTTP_CONFLICT) {

            return Optional.empty();
        }

        throw unexpectedResponse(
                "выдачи device credential",
                response
        );
    }

    public String rotateCredential(
            long pcId,
            String legacyJwt
    ) {
        validateArguments(
                pcId,
                legacyJwt
        );

        HttpResponse<String> response =
                sendPost(
                        buildEndpoint(
                                pcId,
                                true
                        ),
                        legacyJwt
                );

        if (response.statusCode()
                == HTTP_OK) {

            return extractCredential(
                    response.body()
            );
        }

        throw unexpectedResponse(
                "rotation device credential",
                response
        );
    }

    private HttpResponse<String> sendPost(
            URI endpoint,
            String legacyJwt
    ) {
        HttpRequest request =
                HttpRequest.newBuilder()
                        .uri(endpoint)
                        .header(
                                "Authorization",
                                "Bearer " + legacyJwt.strip()
                        )
                        .POST(
                                HttpRequest.BodyPublishers
                                        .noBody()
                        )
                        .build();

        try {
            return httpClient.send(
                    request,
                    HttpResponse.BodyHandlers
                            .ofString()
            );

        } catch (InterruptedException e) {
            Thread.currentThread()
                    .interrupt();

            throw new AgentAuthenticationException(
                    "Получение device credential было прервано",
                    e
            );

        } catch (IOException e) {
            throw new AgentAuthenticationException(
                    "Не удалось обратиться к API device credential",
                    e
            );
        }
    }

    private URI buildEndpoint(
            long pcId,
            boolean rotate
    ) {
        String endpoint =
                apiUrl
                        + "/auth/device-credentials/"
                        + pcId;

        if (rotate) {
            endpoint +=
                    "/rotate";
        }

        try {
            return URI.create(
                    endpoint
            );

        } catch (IllegalArgumentException e) {
            throw new AgentAuthenticationException(
                    "Некорректный URL API device credential",
                    e
            );
        }
    }

    private String extractCredential(
            String responseBody
    ) {
        try {
            JsonNode response =
                    mapper.readTree(
                            responseBody
                    );

            JsonNode credentialNode =
                    response.get(
                            "credential"
                    );

            if (credentialNode == null
                    || credentialNode.isNull()
                    || !credentialNode.isTextual()) {

                throw new AgentAuthenticationException(
                        "Сервер не вернул device credential"
                );
            }

            String credential =
                    credentialNode
                            .asText()
                            .strip();

            if (credential.isBlank()
                    || credential.length()
                    > MAX_CREDENTIAL_LENGTH) {

                throw new AgentAuthenticationException(
                        "Сервер вернул некорректный device credential"
                );
            }

            return credential;

        } catch (AgentAuthenticationException e) {
            throw e;

        } catch (JsonProcessingException e) {
            throw new AgentAuthenticationException(
                    "Не удалось прочитать ответ API device credential",
                    e
            );
        }
    }

    private void validateArguments(
            long pcId,
            String legacyJwt
    ) {
        if (pcId <= 0) {
            throw new IllegalArgumentException(
                    "PC id должен быть больше нуля"
            );
        }

        if (legacyJwt == null
                || legacyJwt.isBlank()) {

            throw new IllegalArgumentException(
                    "Legacy JWT не должен быть пустым"
            );
        }
    }

    private AgentAuthenticationException unexpectedResponse(
            String operation,
            HttpResponse<String> response
    ) {
        return new AgentAuthenticationException(
                "Ошибка "
                        + operation
                        + ". HTTP-статус: "
                        + response.statusCode()
                        + ", ответ сервера: "
                        + response.body()
        );
    }

    private String normalizeApiUrl(
            String value
    ) {
        String normalized =
                value.strip();

        while (normalized.endsWith("/")) {
            normalized =
                    normalized.substring(
                            0,
                            normalized.length() - 1
                    );
        }

        if (normalized.isBlank()) {
            throw new IllegalArgumentException(
                    "URL API не должен быть пустым"
            );
        }

        return normalized;
    }
}