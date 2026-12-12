package com.mercury.process.service;

import com.mercury.process.utils.DLQEventDto;
import org.springframework.http.MediaType;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.retry.annotation.Backoff;
import org.springframework.retry.annotation.Recover;
import org.springframework.retry.annotation.Retryable;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import tools.jackson.databind.JsonNode;

import java.time.Instant;
import java.util.UUID;

@Service
public class WebhookService {

    private final KafkaTemplate<String, DLQEventDto> kafkaTemplate;
    private final RestClient restClient;

    public WebhookService(KafkaTemplate<String, DLQEventDto> kafkaTemplate, RestClient restClient) {
        this.kafkaTemplate = kafkaTemplate;
        this.restClient = restClient;
    }

    @Retryable(
            retryFor = {RestClientException.class},
            recover = "sendToDLQ",
            maxAttempts = 3,
            backoff = @Backoff(delay = 2000, multiplier = 3)
    )
    public boolean tryPostWebHook(UUID processKey, String url, JsonNode payload, String type) {
        postWebhook(url, payload);
        return true;
    }

    public RetryDLQResult retryDLQPostWebHook(String url, String payload) {
        try {
            postWebhook(url, payload);
            return new RetryDLQResult(true, null);
        } catch (RestClientException ex) {
            return new RetryDLQResult(false, ex.toString());
        }
    }

    public record RetryDLQResult(boolean success, String errorMessage) {
    }

    private void postWebhook(String url, Object payload) {
        restClient
                .post()
                .uri(url)
                .contentType(MediaType.APPLICATION_JSON)
                .body(payload)
                .retrieve()
                .toBodilessEntity();
    }

    @Recover
    public boolean sendToDLQ(RestClientException ex, UUID processKey, String url, JsonNode payload, String type) {
        DLQEventDto event = new DLQEventDto(
                processKey,
                url,
                Instant.now(),
                type,
                ex.toString(),
                payload != null ? payload.toString() : null
        );
        kafkaTemplate.send("event-dlq", processKey.toString(), event);
        return false;
    }
}
