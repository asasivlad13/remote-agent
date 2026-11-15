
package com.agent.pc.service;

import com.agent.identity.DeviceCredentialStore;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;

public class PcRenameClient {

    private final String apiUrl;
    private final DeviceCredentialStore credentialStore;
    private final UUID installationId;
    private final HttpClient httpClient;
    private final ObjectMapper objectMapper;

    public PcRenameClient(String apiUrl, DeviceCredentialStore credentialStore, UUID installationId) {
        this.apiUrl = apiUrl;
        this.credentialStore = credentialStore;
        this.installationId = installationId;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .build();
        this.objectMapper = new ObjectMapper();
    }

    public void rename(String newName) throws IOException, InterruptedException {
        String normalizedName = newName == null ? "" : newName.trim();

        if (normalizedName.isBlank()) {
            throw new IllegalArgumentException("Название компьютера не может быть пустым");
        }

        if (normalizedName.length() > 100) {
            throw new IllegalArgumentException("Название компьютера не должно превышать 100 символов");
        }

        String credential = credentialStore.load()
                .orElseThrow(() -> new IllegalStateException("Устройство не авторизовано"));

        String requestBody = objectMapper.writeValueAsString(
                Map.of(
                        "installationId", installationId.toString(),
                        "name", normalizedName
                )
        );

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(apiUrl.replaceAll("/+$", "") + "/agent/pc/name"))
                .timeout(Duration.ofSeconds(20))
                .header("Authorization", "Bearer " + credential)
                .header("Content-Type", "application/json")
                .method("PATCH", HttpRequest.BodyPublishers.ofString(requestBody))
                .build();

        HttpResponse<String> response = httpClient.send(
                request,
                HttpResponse.BodyHandlers.ofString()
        );

        if (response.statusCode() != 200) {
            throw new IOException("Не удалось изменить название компьютера. HTTP " + response.statusCode());
        }
    }
}
