package com.mercury.process.service;

import com.mercury.process.database.model.EventProcessEntity;
import com.mercury.process.database.model.EventStatus;
import com.mercury.process.database.repository.EventProcessRepository;
import com.mercury.process.utils.DebeziumOutboxEventDto;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.serializer.GenericJacksonJsonRedisSerializer;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.support.KafkaHeaders;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.messaging.handler.annotation.Payload;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;

@Service
public class ProcessService {
    private final EventProcessRepository eventProcessRepository;
    private final RedisTemplate<String, List<String>> redisTemplate;
    private final WebhookService webhookService;
    private final Executor webHookExecutor;
    private final RestClient restClient;
    private final EventPersistenceService eventPersistenceService;
    private final String endpointUrl;

    public ProcessService(
            EventProcessRepository eventProcessRepository,
            RedisTemplate<String, List<String>> redisTemplate,
            WebhookService webhookService,
            @Qualifier("webhookexecutor") Executor webHookExecutor,
            RestClient restClient,
            EventPersistenceService eventPersistenceService,
            @Value("${mercury.endpoint-url}") String endpointUrl
    ) {
        this.eventProcessRepository = eventProcessRepository;
        this.redisTemplate = redisTemplate;
        this.webhookService = webhookService;
        this.webHookExecutor = webHookExecutor;
        this.restClient = restClient;
        this.eventPersistenceService = eventPersistenceService;
        this.endpointUrl = endpointUrl;
    }

    @KafkaListener(topics = "outbox.event", properties = {"spring.json.value.default.type=com.mercury.process.utils.DebeziumOutboxEventDto", "spring.json.use.type.headers=false"})
    public void eventConsumer(@Payload DebeziumOutboxEventDto event,
                              @Header(name = KafkaHeaders.RECEIVED_KEY, required = false) String key){
        UUID eventId = UUID.fromString(key.replace("\"", ""));
        if (eventProcessRepository.existsByEventId(eventId)) {
            return;
        }

        JsonNode payload = event.getPayload();

        try {
            eventPersistenceService.saveProcessEntity(eventId, event, payload);
        } catch (DataIntegrityViolationException ex) {
            return;
        }

        fireWebHooks(eventId, event, payload);
    }

    @Transactional
    public void saveProcessEntity(UUID eventId, DebeziumOutboxEventDto eventDto, JsonNode payload){
        EventProcessEntity eventEntity = new EventProcessEntity(eventId, EventStatus.PROCESSING,
            payload.toString(),
            eventDto.toJson(), Instant.now());

        eventProcessRepository.saveAndFlush(eventEntity);
    }

    private List<String> searchInCache(String type){
        List<String> cacheData = redisTemplate.opsForValue().get(type);

        if (cacheData != null){
            return cacheData;
        }
        return ifCacheMiss(type);
    }

    private List<String> ifCacheMiss(String type){
        List<String> response = restClient.get()
                .uri(endpointUrl + "/v1/endpoints/by-event/{type}", type)
                .retrieve()
                .body(new ParameterizedTypeReference<>() {
            });

        if (response == null || response.isEmpty()){
            throw new RuntimeException();
        }

        redisTemplate.opsForValue().set(type, response, Duration.ofMinutes(15));

        return response;
    }

    public void fireWebHooks(UUID key, DebeziumOutboxEventDto event, JsonNode payload) {
        String type = event.getType();
        List<String> urlsList = searchInCache(type);

        List<CompletableFuture<Boolean>> futures = urlsList.stream().map(
                url -> CompletableFuture.supplyAsync(
                        () -> webhookService.tryPostWebHook(
                                key, url, payload, type
                        ), webHookExecutor)).toList();

        List<Boolean> results = futures.stream()
                .map(CompletableFuture::join).toList();

        boolean allSucceeded = results.stream()
                .allMatch(Boolean::booleanValue);

        EventProcessEntity eventEntity = eventProcessRepository.findByEventId(key)
                .orElseGet(() -> new EventProcessEntity(
                        key,
                        EventStatus.PROCESSING,
                        payload.toString(),
                        event.toJson(),
                        Instant.now()
                ));

        if (allSucceeded) {
            eventEntity.setStatus(EventStatus.SUCCESS);
        } else {
            eventEntity.setStatus(EventStatus.FAILED);
        }

        eventProcessRepository.save(eventEntity);
    }
}
