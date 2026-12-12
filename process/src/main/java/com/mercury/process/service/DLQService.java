package com.mercury.process.service;

import com.mercury.process.config.KafkaTopicConfig;
import com.mercury.process.database.model.DlqStatus;
import com.mercury.process.database.model.EventProcessDlqEntity;
import com.mercury.process.database.model.EventProcessEntity;
import com.mercury.process.database.model.EventStatus;
import com.mercury.process.database.repository.EventProcessDlqRepository;
import com.mercury.process.database.repository.EventProcessRepository;
import com.mercury.process.utils.DLQEventDto;
import jakarta.persistence.EntityNotFoundException;
import jakarta.persistence.criteria.Predicate;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.KafkaHeaders;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.messaging.handler.annotation.Payload;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;

@Service
public class DLQService {

    private final EventProcessDlqRepository eventProcessDlqRepository;
    private final EventProcessRepository eventProcessRepository;
    private final WebhookService webhookService;
    private final KafkaTemplate<String, DLQEventDto> kafkaTemplate;
    private final Executor webHookExecutor;

    public DLQService(EventProcessDlqRepository eventProcessDlqRepository,
                      EventProcessRepository eventProcessRepository,
                      WebhookService webhookService,
                      KafkaTemplate<String, DLQEventDto> kafkaTemplate,
                      @Qualifier("webhookexecutor") Executor webHookExecutor) {
        this.eventProcessDlqRepository = eventProcessDlqRepository;
        this.eventProcessRepository = eventProcessRepository;
        this.webhookService = webhookService;
        this.kafkaTemplate = kafkaTemplate;
        this.webHookExecutor = webHookExecutor;
    }

    @KafkaListener(topics = "event-dlq", properties = {"spring.json.value.default.type=com.mercury.process.utils.DLQEventDto", "spring.json.use.type.headers=false"})
    @Transactional
    public void consumeEventDLQ(@Payload DLQEventDto eventDLQ,
                                @Header(name = KafkaHeaders.RECEIVED_KEY, required = false) String key) {
        UUID processId = eventDLQ.getProcessId() != null
                ? eventDLQ.getProcessId()
                : UUID.fromString(key.replace("\"", ""));

        //chega

        EventProcessDlqEntity entity = new EventProcessDlqEntity(
                null,
                processId,
                DlqStatus.TO_PROCESS,
                eventDLQ.getPayload() != null ? eventDLQ.getPayload() : "{}",
                eventDLQ.getUrl(),
                eventDLQ.getFailedAt() != null ? eventDLQ.getFailedAt() : Instant.now(),
                eventDLQ.getType(),
                0,
                eventDLQ.getErrorMessage()
        );

        eventProcessDlqRepository.save(entity);

    }
    @KafkaListener(topics = "eventDLQ-retry", properties = {"spring.json.value.default.type=com.mercury.process.utils.DLQEventDto", "spring.json.use.type.headers=false"})
    @Transactional
    public void retryEventDLQ(@Payload DLQEventDto eventDLQ,
                              @Header(name = KafkaHeaders.RECEIVED_KEY, required = false) String key) {
        if (key == null) {
            return;
        }

        EventProcessDlqEntity processDlq = eventProcessDlqRepository.findById(UUID.fromString(key.replace("\"", ""))).orElse(null);
        if (processDlq == null) {
            return;
        }
        if (processDlq.getStatus() == DlqStatus.SUCCESS){
            return;
        }

        WebhookService.RetryDLQResult retryDLQ = webhookService.retryDLQPostWebHook(eventDLQ.getUrl(), eventDLQ.getPayload());

        if (!retryDLQ.success()) {
            int currentAttempts = processDlq.getAttempts() != null ? processDlq.getAttempts() : 0;
            processDlq.setAttempts(currentAttempts + 1);
            processDlq.setErrorMessage(retryDLQ.errorMessage());
            processDlq.setFailedAt(Instant.now());
            return;
        }

        processDlq.setStatus(DlqStatus.SUCCESS);
        processDlq.setErrorMessage(null);

        UUID processId = eventDLQ.getProcessId() != null ? eventDLQ.getProcessId() : processDlq.getProcessId();
        if (processId == null) {
            return;
        }

        boolean allIsDone = eventProcessDlqRepository.areAllSuccessByProcessId(processId);
        if (allIsDone) {
            eventProcessRepository.findByEventId(processId)
                    .ifPresent(eventProcess -> eventProcess.setStatus(EventStatus.SUCCESS));
        }
    }

    @Transactional(readOnly = true)
    public void sendToRetryDLQ(UUID id) {
        EventProcessDlqEntity entity = eventProcessDlqRepository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("DLQ event not found with id: " + id));
        if (entity.getStatus().equals(DlqStatus.SUCCESS)){
            throw new RuntimeException();
        }
        sendToRetryTopic(entity);
    }

    @Transactional(readOnly = true)
    public int sendAllToProcessToRetryDLQ() {
        List<EventProcessDlqEntity> pendingEvents = eventProcessDlqRepository.findByStatus(DlqStatus.TO_PROCESS);

        List<CompletableFuture<Void>> futures = pendingEvents.stream()
                .map(entity -> CompletableFuture.runAsync(() -> sendToRetryTopic(entity), webHookExecutor))
                .toList();

        CompletableFuture.allOf(futures.toArray(CompletableFuture[]::new)).join();

        return pendingEvents.size();
    }

    @Transactional(readOnly = true)
    public Page<EventProcessDlqEntity> findAllPaginated(DlqStatus status,
                                                        UUID processId,
                                                        String url,
                                                        String type,
                                                        Instant failedAtStart,
                                                        Instant failedAtEnd,
                                                        Pageable pageable) {
        Specification<EventProcessDlqEntity> specification = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();

            if (status != null) {
                predicates.add(cb.equal(root.get("status"), status));
            }
            if (processId != null) {
                predicates.add(cb.equal(root.get("processId"), processId));
            }
            if (url != null && !url.isBlank()) {
                predicates.add(cb.like(cb.lower(root.get("url")), "%" + url.toLowerCase() + "%"));
            }
            if (type != null && !type.isBlank()) {
                predicates.add(cb.equal(root.get("type"), type));
            }
            if (failedAtStart != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("failedAt"), failedAtStart));
            }
            if (failedAtEnd != null) {
                predicates.add(cb.lessThanOrEqualTo(root.get("failedAt"), failedAtEnd));
            }

            return cb.and(predicates.toArray(Predicate[]::new));
        };

        return eventProcessDlqRepository.findAll(specification, pageable);
    }

    private void sendToRetryTopic(EventProcessDlqEntity entity) {
        DLQEventDto dto = new DLQEventDto(
                entity.getProcessId(),
                entity.getUrl(),
                entity.getFailedAt(),
                entity.getType(),
                entity.getErrorMessage(),
                entity.getPayload()
        );
        kafkaTemplate.send(KafkaTopicConfig.EVENT_DLQ_RETRY, entity.getId().toString(), dto);
    }
}
