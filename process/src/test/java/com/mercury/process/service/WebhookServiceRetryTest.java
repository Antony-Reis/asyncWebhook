package com.mercury.process.service;

import com.mercury.process.utils.DLQEventDto;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.aop.support.AopUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.retry.annotation.EnableRetry;
import org.springframework.retry.backoff.Sleeper;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.test.web.client.ExpectedCount;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

@SpringJUnitConfig(WebhookServiceRetryTest.TestConfig.class)
class WebhookServiceRetryTest {

    @Configuration
    @EnableRetry
    static class TestConfig {

        @Bean
        Sleeper noOpSleeper() {
            return backOffPeriod -> {
            };
        }

        @Bean
        RestClient.Builder restClientBuilder() {
            return RestClient.builder();
        }

        @Bean
        MockRestServiceServer mockRestServiceServer(RestClient.Builder builder) {
            return MockRestServiceServer.bindTo(builder).build();
        }

        @Bean
        RestClient restClient(RestClient.Builder builder) {
            return builder.build();
        }

        @Bean
        @SuppressWarnings("unchecked")
        KafkaTemplate<String, DLQEventDto> kafkaTemplate() {
            return mock(KafkaTemplate.class);
        }

        @Bean
        WebhookService webhookService(KafkaTemplate<String, DLQEventDto> kafkaTemplate, RestClient restClient) {
            return new WebhookService(kafkaTemplate, restClient);
        }
    }

    @Autowired
    private WebhookService webhookService;

    @Autowired
    private MockRestServiceServer mockServer;

    @Autowired
    private KafkaTemplate<String, DLQEventDto> kafkaTemplate;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @BeforeEach
    void setUp() {
        mockServer.reset();
        reset(kafkaTemplate);
    }

    @Test
    void shouldCreateAopProxyAndRecoverToDlqAfterMaxAttempts() {
        assertThat(AopUtils.isAopProxy(webhookService)).isTrue();

        UUID processKey = UUID.randomUUID();
        String url = "https://example.com/webhook";
        JsonNode payload = objectMapper.readTree("{\"userId\":1}");

        mockServer.expect(ExpectedCount.times(3), requestTo(url))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withServerError());

        boolean result = webhookService.tryPostWebHook(processKey, url, payload, "USER_CREATED");

        assertThat(result).isFalse();
        mockServer.verify();

        ArgumentCaptor<DLQEventDto> captor = ArgumentCaptor.forClass(DLQEventDto.class);
        verify(kafkaTemplate).send(eq("event-dlq"), eq(processKey.toString()), captor.capture());

        DLQEventDto dlqEvent = captor.getValue();
        assertThat(dlqEvent.getProcessId()).isEqualTo(processKey);
        assertThat(dlqEvent.getUrl()).isEqualTo(url);
        assertThat(dlqEvent.getType()).isEqualTo("USER_CREATED");
        assertThat(dlqEvent.getPayload()).isEqualTo("{\"userId\":1}");
        assertThat(dlqEvent.getErrorMessage()).isNotBlank();
    }

    @Test
    void shouldSucceedOnRetryBeforeReachingRecover() {
        UUID processKey = UUID.randomUUID();
        String url = "https://example.com/webhook";
        JsonNode payload = objectMapper.readTree("{\"userId\":2}");

        mockServer.expect(ExpectedCount.once(), requestTo(url))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withServerError());
        mockServer.expect(ExpectedCount.once(), requestTo(url))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess());

        boolean result = webhookService.tryPostWebHook(processKey, url, payload, "USER_CREATED");

        assertThat(result).isTrue();
        mockServer.verify();
        verifyNoInteractions(kafkaTemplate);
    }
}
