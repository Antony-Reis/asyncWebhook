package com.mercury.process.service;

import com.mercury.process.database.model.EventProcessEntity;
import com.mercury.process.database.model.EventStatus;
import com.mercury.process.database.repository.EventProcessRepository;
import com.mercury.process.utils.DebeziumOutboxEventDto;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Executor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

@ExtendWith(MockitoExtension.class)
@DisplayName("ProcessService & Auxiliary Functions - Unit Tests")
class ProcessServiceTest {

    private static final String ENDPOINT_BASE_URL = "http://localhost:8081";

    @Mock
    private EventProcessRepository eventProcessRepository;

    @Mock
    private RedisTemplate<String, List<String>> redisTemplate;

    @Mock
    private ValueOperations<String, List<String>> valueOperations;

    @Mock
    private WebhookService webhookService;

    @Mock
    private EventPersistenceService eventPersistenceService;

    private MockRestServiceServer mockServer;
    private ProcessService processService;
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final Executor directExecutor = Runnable::run;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        mockServer = MockRestServiceServer.bindTo(builder).build();
        RestClient restClient = builder.build();

        processService = new ProcessService(
                eventProcessRepository,
                redisTemplate,
                webhookService,
                directExecutor,
                restClient,
                eventPersistenceService,
                ENDPOINT_BASE_URL
        );
    }

    @Nested
    @DisplayName("Tests for auxiliary cache functions (searchInCache & ifCacheMiss)")
    class CacheHelperTests {

        @Test
        @DisplayName("searchInCache: should return cached URLs on Redis hit without calling endpoint service")
        void shouldReturnCachedUrlsOnCacheHit() {
            List<String> cachedUrls = List.of("https://hook1.example.com", "https://hook2.example.com");
            when(redisTemplate.opsForValue()).thenReturn(valueOperations);
            when(valueOperations.get("order_paid")).thenReturn(cachedUrls);

            @SuppressWarnings("unchecked")
            List<String> result = ReflectionTestUtils.invokeMethod(processService, "searchInCache", "order_paid");

            assertThat(result).isEqualTo(cachedUrls);
            verify(valueOperations).get("order_paid");
            verify(valueOperations, never()).set(any(), any(), any(Duration.class));
            mockServer.verify();
        }

        @Test
        @DisplayName("searchInCache -> ifCacheMiss: should fetch URLs via RestClient and store in Redis for 15 minutes on cache miss")
        void shouldFetchFromEndpointServiceAndCacheOnCacheMiss() {
            when(redisTemplate.opsForValue()).thenReturn(valueOperations);
            when(valueOperations.get("order_paid")).thenReturn(null);

            mockServer.expect(requestTo(ENDPOINT_BASE_URL + "/v1/endpoints/by-event/order_paid"))
                    .andExpect(method(HttpMethod.GET))
                    .andRespond(withSuccess("[\"https://hook1.example.com\",\"https://hook2.example.com\"]", MediaType.APPLICATION_JSON));

            @SuppressWarnings("unchecked")
            List<String> result = ReflectionTestUtils.invokeMethod(processService, "searchInCache", "order_paid");

            assertThat(result).containsExactly("https://hook1.example.com", "https://hook2.example.com");
            verify(valueOperations).set(
                    eq("order_paid"),
                    eq(List.of("https://hook1.example.com", "https://hook2.example.com")),
                    eq(Duration.ofMinutes(15))
            );
            mockServer.verify();
        }

        @Test
        @DisplayName("ifCacheMiss: should throw RuntimeException and not cache when endpoint service returns empty list")
        void shouldThrowExceptionAndSkipCacheWhenEndpointListIsEmpty() {
            mockServer.expect(requestTo(ENDPOINT_BASE_URL + "/v1/endpoints/by-event/unknown_event"))
                    .andExpect(method(HttpMethod.GET))
                    .andRespond(withSuccess("[]", MediaType.APPLICATION_JSON));

            assertThatThrownBy(() -> ReflectionTestUtils.invokeMethod(processService, "ifCacheMiss", "unknown_event"))
                    .isInstanceOf(RuntimeException.class);

            verifyNoInteractions(redisTemplate);
            mockServer.verify();
        }
    }

    @Nested
    @DisplayName("Tests for saveProcessEntity")
    class SaveProcessEntityTests {

        @Test
        @DisplayName("Should persist and flush EventProcessEntity with PROCESSING status")
        void shouldSaveAndFlushProcessEntity() {
            UUID eventId = UUID.randomUUID();
            JsonNode payload = objectMapper.readTree("{\"userId\":42}");
            DebeziumOutboxEventDto dto = new DebeziumOutboxEventDto("user_created", payload);

            processService.saveProcessEntity(eventId, dto, payload);

            ArgumentCaptor<EventProcessEntity> captor = ArgumentCaptor.forClass(EventProcessEntity.class);
            verify(eventProcessRepository).saveAndFlush(captor.capture());

            EventProcessEntity saved = captor.getValue();
            assertThat(saved.getEventId()).isEqualTo(eventId);
            assertThat(saved.getStatus()).isEqualTo(EventStatus.PROCESSING);
            assertThat(saved.getPayload()).isEqualTo("{\"userId\":42}");
            assertThat(saved.getOriginalEvent()).isEqualTo(dto.toJson());
            assertThat(saved.getReceivedAt()).isNotNull();
        }
    }

    @Nested
    @DisplayName("Tests for fireWebHooks")
    class FireWebHooksTests {

        @Test
        @DisplayName("Should mark EventProcessEntity as SUCCESS when all webhooks succeed")
        void shouldMarkSuccessWhenAllWebhooksSucceed() {
            UUID eventId = UUID.randomUUID();
            JsonNode payload = objectMapper.readTree("{\"orderId\":10}");
            DebeziumOutboxEventDto event = new DebeziumOutboxEventDto("order_paid", payload);
            List<String> urls = List.of("https://a.example.com/hook", "https://b.example.com/hook");

            when(redisTemplate.opsForValue()).thenReturn(valueOperations);
            when(valueOperations.get("order_paid")).thenReturn(urls);
            when(webhookService.tryPostWebHook(eventId, "https://a.example.com/hook", payload, "order_paid")).thenReturn(true);
            when(webhookService.tryPostWebHook(eventId, "https://b.example.com/hook", payload, "order_paid")).thenReturn(true);

            EventProcessEntity existingEntity = new EventProcessEntity(
                    eventId, EventStatus.PROCESSING, payload.toString(), event.toJson(), Instant.now()
            );
            when(eventProcessRepository.findByEventId(eventId)).thenReturn(Optional.of(existingEntity));

            processService.fireWebHooks(eventId, event, payload);

            assertThat(existingEntity.getStatus()).isEqualTo(EventStatus.SUCCESS);
            verify(eventProcessRepository).save(existingEntity);
        }

        @Test
        @DisplayName("Should mark EventProcessEntity as FAILED when at least one webhook fails")
        void shouldMarkFailedWhenAnyWebhookFails() {
            UUID eventId = UUID.randomUUID();
            JsonNode payload = objectMapper.readTree("{\"orderId\":11}");
            DebeziumOutboxEventDto event = new DebeziumOutboxEventDto("order_paid", payload);
            List<String> urls = List.of("https://ok.example.com/hook", "https://fail.example.com/hook");

            when(redisTemplate.opsForValue()).thenReturn(valueOperations);
            when(valueOperations.get("order_paid")).thenReturn(urls);
            when(webhookService.tryPostWebHook(eventId, "https://ok.example.com/hook", payload, "order_paid")).thenReturn(true);
            when(webhookService.tryPostWebHook(eventId, "https://fail.example.com/hook", payload, "order_paid")).thenReturn(false);
            when(eventProcessRepository.findByEventId(eventId)).thenReturn(Optional.empty());

            processService.fireWebHooks(eventId, event, payload);

            ArgumentCaptor<EventProcessEntity> captor = ArgumentCaptor.forClass(EventProcessEntity.class);
            verify(eventProcessRepository).save(captor.capture());
            assertThat(captor.getValue().getEventId()).isEqualTo(eventId);
            assertThat(captor.getValue().getStatus()).isEqualTo(EventStatus.FAILED);
        }
    }

    @Nested
    @DisplayName("Tests for eventConsumer")
    class EventConsumerTests {

        @Test
        @DisplayName("Should strip quotes from key, persist processing record, and fire webhooks")
        void shouldConsumeNewEventAndFireWebhooks() {
            UUID eventId = UUID.randomUUID();
            String quotedKey = "\"" + eventId + "\"";
            JsonNode payload = objectMapper.readTree("{\"userId\":1}");
            DebeziumOutboxEventDto event = new DebeziumOutboxEventDto("user_created", payload);

            when(eventProcessRepository.existsByEventId(eventId)).thenReturn(false);
            when(redisTemplate.opsForValue()).thenReturn(valueOperations);
            when(valueOperations.get("user_created")).thenReturn(List.of("https://hook.example.com"));
            when(webhookService.tryPostWebHook(eventId, "https://hook.example.com", payload, "user_created")).thenReturn(true);
            when(eventProcessRepository.findByEventId(eventId)).thenReturn(Optional.empty());

            processService.eventConsumer(event, quotedKey);

            verify(eventPersistenceService).saveProcessEntity(eventId, event, payload);
            verify(webhookService).tryPostWebHook(eventId, "https://hook.example.com", payload, "user_created");
            verify(eventProcessRepository).save(any(EventProcessEntity.class));
        }

        @Test
        @DisplayName("Should skip processing when eventId already exists in repository")
        void shouldSkipWhenEventIdAlreadyExists() {
            UUID eventId = UUID.randomUUID();
            JsonNode payload = objectMapper.readTree("{\"userId\":1}");
            DebeziumOutboxEventDto event = new DebeziumOutboxEventDto("user_created", payload);

            when(eventProcessRepository.existsByEventId(eventId)).thenReturn(true);

            processService.eventConsumer(event, "\"" + eventId + "\"");

            verifyNoInteractions(eventPersistenceService, webhookService, redisTemplate);
        }

        @Test
        @DisplayName("Should ignore duplicate event when saveProcessEntity throws DataIntegrityViolationException")
        void shouldReturnGracefullyOnConcurrentDuplicateInsert() {
            UUID eventId = UUID.randomUUID();
            JsonNode payload = objectMapper.readTree("{\"userId\":1}");
            DebeziumOutboxEventDto event = new DebeziumOutboxEventDto("user_created", payload);

            when(eventProcessRepository.existsByEventId(eventId)).thenReturn(false);
            doThrow(new DataIntegrityViolationException("Duplicate event_id"))
                    .when(eventPersistenceService).saveProcessEntity(eventId, event, payload);

            processService.eventConsumer(event, eventId.toString());

            verify(eventPersistenceService).saveProcessEntity(eventId, event, payload);
            verifyNoInteractions(webhookService, redisTemplate);
        }
    }
}
