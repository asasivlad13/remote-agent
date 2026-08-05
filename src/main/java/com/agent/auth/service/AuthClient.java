package com.agent.auth.service;

import com.agent.config.AgentConfig;
import com.agent.exception.AgentAuthenticationException;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.HashMap;
import java.util.Map;

public class AuthClient {

    private static final int HTTP_OK = 200;

    private final AgentConfig config;
    private final HttpClient httpClient;
    private final ObjectMapper mapper;

    public AuthClient(AgentConfig config) {
        this(
                config,
                HttpClient.newHttpClient(),
                new ObjectMapper()
        );
    }

    public AuthClient(
            AgentConfig config,
            HttpClient httpClient,
            ObjectMapper mapper) {

        if (config == null) {
            throw new IllegalArgumentException(
                    "AgentConfig не должен быть null"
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

        this.config = config;
        this.httpClient = httpClient;
        this.mapper = mapper;
    }

    public String getToken() {
        try {
            String requestBody = createRequestBody();
            HttpRequest request = createRequest(requestBody);

            HttpResponse<String> response = httpClient.send(
                    request,
                    HttpResponse.BodyHandlers.ofString()
            );

            validateResponse(response);

            return extractToken(response.body());

        } catch (AgentAuthenticationException e) {
            throw e;

        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();

            throw new AgentAuthenticationException(
                    "Авторизация агента была прервана",
                    e
            );

        } catch (IOException e) {
            throw new AgentAuthenticationException(
                    "Не удалось подключиться к серверу авторизации",
                    e
            );
        }
    }

    private String createRequestBody() {
        Map<String, String> body = new HashMap<>();

        body.put(
                "username",
                config.getUsername()
        );

        body.put(
                "password",
                config.getPassword()
        );

        try {
            return mapper.writeValueAsString(body);

        } catch (JsonProcessingException e) {
            throw new AgentAuthenticationException(
                    "Не удалось сформировать запрос авторизации",
                    e
            );
        }
    }

    private HttpRequest createRequest(
            String requestBody) {

        try {
            return HttpRequest.newBuilder()
                    .uri(URI.create(config.getAuthUrl()))
                    .header(
                            "Content-Type",
                            "application/json"
                    )
                    .POST(
                            HttpRequest.BodyPublishers
                                    .ofString(requestBody)
                    )
                    .build();

        } catch (IllegalArgumentException e) {
            throw new AgentAuthenticationException(
                    "Некорректный адрес сервера авторизации: "
                            + config.getAuthUrl(),
                    e
            );
        }
    }

    private void validateResponse(
            HttpResponse<String> response) {

        if (response.statusCode() == HTTP_OK) {
            return;
        }

        throw new AgentAuthenticationException(
                "Ошибка авторизации агента. HTTP-статус: "
                        + response.statusCode()
                        + ", ответ сервера: "
                        + response.body()
        );
    }

    private String extractToken(
            String responseBody) {

        try {
            JsonNode jsonResponse =
                    mapper.readTree(responseBody);

            JsonNode tokenNode =
                    jsonResponse.get("token");

            if (tokenNode == null
                    || tokenNode.isNull()
                    || tokenNode.asText().isBlank()) {

                throw new AgentAuthenticationException(
                        "Сервер авторизации не вернул токен"
                );
            }

            return tokenNode.asText();

        } catch (AgentAuthenticationException e) {
            throw e;

        } catch (JsonProcessingException e) {
            throw new AgentAuthenticationException(
                    "Не удалось прочитать ответ сервера авторизации",
                    e
            );
        }
    }
}