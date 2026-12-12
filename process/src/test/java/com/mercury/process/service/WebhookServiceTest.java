package com.mercury.process.service;

import com.mercury.process.utils.DLQEventDto;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

@ExtendWith(MockitoExtension.class)
@DisplayName("WebhookService & Auxiliary Functions - Unit Tests")
class WebhookServiceTest {

    @Mock
    private KafkaTemplate<String, DLQEventDto> kafkaTemplate;

    private MockRestServiceServer mockServer;
    private WebhookService webhookService;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        mockServer = MockRestServiceServer.bindTo(builder).build();
        webhookService = new WebhookService(kafkaTemplate, builder.build());
    }

    @Nested
    @DisplayName("Tests for tryPostWebHook & postWebhook helper")
    class PostWebhookTests {

        @Test
        @DisplayName("tryPostWebHook: should POST JSON payload and return true on 2xx response")
        void shouldReturnTrueWhenPostSucceeds() {
            UUID processKey = UUID.randomUUID();
            JsonNode payload = objectMapper.readTree("{\"event\":\"ok\"}");

            mockServer.expect(requestTo("https://example.com/webhook"))
                    .andExpect(method(HttpMethod.POST))
                    .andExpect(content().contentType(MediaType.APPLICATION_JSON))
                    .andExpect(content().json("{\"event\":\"ok\"}"))
                    .andRespond(withSuccess());

            boolean result = webhookService.tryPostWebHook(processKey, "https://example.com/webhook", payload, "order_paid");

            assertThat(result).isTrue();
            mockServer.verify();
        }

        @Test
        @DisplayName("postWebhook helper: should throw RestClientException when target responds with 5xx")
        void shouldThrowRestClientExceptionOnServerError() {
            mockServer.expect(requestTo("https://httpbin.org/status/500"))
                    .andExpect(method(HttpMethod.POST))
                    .andRespond(withServerError());

            assertThatThrownBy(() -> ReflectionTestUtils.invokeMethod(
                    webhookService, "postWebhook", "https://httpbin.org/status/500", "{\"a\":1}"
            )).isInstanceOf(RestClientException.class);

            mockServer.verify();
        }
    }

    @Nested
    @DisplayName("Tests for retryDLQPostWebHook")
    class RetryDlqPostWebhookTests {

        @Test
        @DisplayName("Should return RetryDLQResult(true, null) when retry POST succeeds")
        void shouldReturnSuccessResultWhenRetryPostSucceeds() {
            mockServer.expect(requestTo("https://example.com/retry"))
                    .andExpect(method(HttpMethod.POST))
                    .andRespond(withSuccess());

            WebhookService.RetryDLQResult result = webhookService.retryDLQPostWebHook("https://example.com/retry", "{\"retry\":true}");

            assertThat(result.success()).isTrue();
            assertThat(result.errorMessage()).isNull();
            mockServer.verify();
        }

        @Test
        @DisplayName("Should catch RestClientException and return RetryDLQResult(false, errorMessage)")
        void shouldCatchExceptionAndReturnFailureResult() {
            mockServer.expect(requestTo("https://httpbin.org/status/500"))
                    .andExpect(method(HttpMethod.POST))
                    .andRespond(withServerError());

            WebhookService.RetryDLQResult result = webhookService.retryDLQPostWebHook("https://httpbin.org/status/500", "{\"retry\":true}");

            assertThat(result.success()).isFalse();
            assertThat(result.errorMessage()).contains("500");
            mockServer.verify();
        }
    }

    @Nested
    @DisplayName("Tests for sendToDLQ recovery method")
    class SendToDlqTests {

        @Test
        @DisplayName("Should publish DLQEventDto with serialized payload to event-dlq and return false")
        void shouldPublishDlqEventAndReturnFalse() {
            UUID processKey = UUID.randomUUID();
            JsonNode payload = objectMapper.readTree("{\"orderId\":77}");
            RestClientException ex = new RestClientException("Connection refused");

            boolean result = webhookService.sendToDLQ(ex, processKey, "https://example.com/hook", payload, "order_paid");

            assertThat(result).isFalse();

            ArgumentCaptor<DLQEventDto> captor = ArgumentCaptor.forClass(DLQEventDto.class);
            verify(kafkaTemplate).send(eq("event-dlq"), eq(processKey.toString()), captor.capture());

            DLQEventDto sent = captor.getValue();
            assertThat(sent.getProcessId()).isEqualTo(processKey);
            assertThat(sent.getUrl()).isEqualTo("https://example.com/hook");
            assertThat(sent.getType()).isEqualTo("order_paid");
            assertThat(sent.getPayload()).isEqualTo("{\"orderId\":77}");
            assertThat(sent.getErrorMessage()).contains("Connection refused");
            assertThat(sent.getFailedAt()).isNotNull();
        }

        @Test
        @DisplayName("Should handle null payload gracefully when building DLQEventDto")
        void shouldHandleNullPayloadInSendToDlq() {
            UUID processKey = UUID.randomUUID();
            RestClientException ex = new RestClientException("500 Server Error");

            boolean result = webhookService.sendToDLQ(ex, processKey, "https://example.com/hook", null, "order_paid");

            assertThat(result).isFalse();

            ArgumentCaptor<DLQEventDto> captor = ArgumentCaptor.forClass(DLQEventDto.class);
            verify(kafkaTemplate).send(eq("event-dlq"), eq(processKey.toString()), captor.capture());
            assertThat(captor.getValue().getPayload()).isNull();
        }
    }
}
