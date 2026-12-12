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
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Expression;
import jakarta.persistence.criteria.Path;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.util.ReflectionTestUtils;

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

@ExtendWith(MockitoExtension.class)
@DisplayName("DLQService & Auxiliary Functions - Unit Tests")
class DLQServiceTest {

    @Mock
    private EventProcessDlqRepository eventProcessDlqRepository;

    @Mock
    private EventProcessRepository eventProcessRepository;

    @Mock
    private WebhookService webhookService;

    @Mock
    private KafkaTemplate<String, DLQEventDto> kafkaTemplate;

    private DLQService dlqService;
    private final Executor directExecutor = Runnable::run;

    @BeforeEach
    void setUp() {
        dlqService = new DLQService(
                eventProcessDlqRepository,
                eventProcessRepository,
                webhookService,
                kafkaTemplate,
                directExecutor
        );
    }

    @Nested
    @DisplayName("Tests for consumeEventDLQ")
    class ConsumeEventDlqTests {

        @Test
        @DisplayName("Should persist EventProcessDlqEntity using fields from DLQEventDto")
        void shouldPersistDlqEntityFromDto() {
            UUID processId = UUID.randomUUID();
            Instant failedAt = Instant.parse("2026-12-12T15:00:00Z");
            DLQEventDto dto = new DLQEventDto(
                    processId,
                    "https://example.com/webhook",
                    failedAt,
                    "order_paid",
                    "500 Internal Server Error",
                    "{\"orderId\":1}"
            );

            dlqService.consumeEventDLQ(dto, "\"" + processId + "\"");

            ArgumentCaptor<EventProcessDlqEntity> captor = ArgumentCaptor.forClass(EventProcessDlqEntity.class);
            verify(eventProcessDlqRepository).save(captor.capture());

            EventProcessDlqEntity saved = captor.getValue();
            assertThat(saved.getProcessId()).isEqualTo(processId);
            assertThat(saved.getStatus()).isEqualTo(DlqStatus.TO_PROCESS);
            assertThat(saved.getPayload()).isEqualTo("{\"orderId\":1}");
            assertThat(saved.getUrl()).isEqualTo("https://example.com/webhook");
            assertThat(saved.getFailedAt()).isEqualTo(failedAt);
            assertThat(saved.getType()).isEqualTo("order_paid");
            assertThat(saved.getAttempts()).isZero();
            assertThat(saved.getErrorMessage()).isEqualTo("500 Internal Server Error");
        }

        @Test
        @DisplayName("Should fallback to Kafka key when processId is null and apply defaults for null payload and failedAt")
        void shouldFallbackToKeyAndDefaultPayloadAndFailedAt() {
            UUID keyUuid = UUID.randomUUID();
            DLQEventDto dto = new DLQEventDto(null, "https://example.com/webhook", null, "user_created", "Timeout", null);

            dlqService.consumeEventDLQ(dto, "\"" + keyUuid + "\"");

            ArgumentCaptor<EventProcessDlqEntity> captor = ArgumentCaptor.forClass(EventProcessDlqEntity.class);
            verify(eventProcessDlqRepository).save(captor.capture());

            EventProcessDlqEntity saved = captor.getValue();
            assertThat(saved.getProcessId()).isEqualTo(keyUuid);
            assertThat(saved.getPayload()).isEqualTo("{}");
            assertThat(saved.getFailedAt()).isNotNull();
            assertThat(saved.getStatus()).isEqualTo(DlqStatus.TO_PROCESS);
        }
    }

    @Nested
    @DisplayName("Tests for retryEventDLQ")
    class RetryEventDlqTests {

        @Test
        @DisplayName("Should return early when key is null, entity not found, or entity is already SUCCESS")
        void shouldReturnEarlyForInvalidOrCompletedDlqEntry() {
            UUID dlqId = UUID.randomUUID();
            DLQEventDto dto = new DLQEventDto(UUID.randomUUID(), "https://example.com", Instant.now(), "order_paid");

            dlqService.retryEventDLQ(dto, null);
            verifyNoInteractions(eventProcessDlqRepository, webhookService);

            when(eventProcessDlqRepository.findById(dlqId)).thenReturn(Optional.empty());
            dlqService.retryEventDLQ(dto, "\"" + dlqId + "\"");
            verifyNoInteractions(webhookService);

            EventProcessDlqEntity alreadySuccess = new EventProcessDlqEntity(
                    dlqId, UUID.randomUUID(), DlqStatus.SUCCESS, "{}", "https://example.com", Instant.now(), "order_paid", 1, null
            );
            when(eventProcessDlqRepository.findById(dlqId)).thenReturn(Optional.of(alreadySuccess));
            dlqService.retryEventDLQ(dto, dlqId.toString());
            verifyNoInteractions(webhookService);
        }

        @Test
        @DisplayName("Should increment attempts and update errorMessage and failedAt when retry POST fails")
        void shouldIncrementAttemptsWhenRetryFails() {
            UUID dlqId = UUID.randomUUID();
            UUID processId = UUID.randomUUID();
            Instant previousFailure = Instant.parse("2026-12-12T10:00:00Z");

            EventProcessDlqEntity entity = new EventProcessDlqEntity(
                    dlqId, processId, DlqStatus.TO_PROCESS, "{\"id\":1}", "https://example.com/fail",
                    previousFailure, "order_paid", 2, "Old error"
            );
            when(eventProcessDlqRepository.findById(dlqId)).thenReturn(Optional.of(entity));
            when(webhookService.retryDLQPostWebHook("https://example.com/fail", "{\"id\":1}"))
                    .thenReturn(new WebhookService.RetryDLQResult(false, "503 Service Unavailable"));

            DLQEventDto dto = new DLQEventDto(processId, "https://example.com/fail", previousFailure, "order_paid", "Old error", "{\"id\":1}");
            dlqService.retryEventDLQ(dto, "\"" + dlqId + "\"");

            assertThat(entity.getStatus()).isEqualTo(DlqStatus.TO_PROCESS);
            assertThat(entity.getAttempts()).isEqualTo(3);
            assertThat(entity.getErrorMessage()).isEqualTo("503 Service Unavailable");
            assertThat(entity.getFailedAt()).isAfter(previousFailure);
            verifyNoInteractions(eventProcessRepository);
        }

        @Test
        @DisplayName("Should mark DLQ as SUCCESS and update EventProcessEntity to SUCCESS when all DLQ items for processId succeeded")
        void shouldMarkDlqAndParentProcessAsSuccessWhenAllDone() {
            UUID dlqId = UUID.randomUUID();
            UUID processId = UUID.randomUUID();

            EventProcessDlqEntity dlqEntity = new EventProcessDlqEntity(
                    dlqId, processId, DlqStatus.TO_PROCESS, "{\"id\":1}", "https://example.com/ok",
                    Instant.now(), "order_paid", 1, "Previous error"
            );
            EventProcessEntity parentProcess = new EventProcessEntity(
                    processId, EventStatus.FAILED, "{\"id\":1}", "{}", Instant.now()
            );

            when(eventProcessDlqRepository.findById(dlqId)).thenReturn(Optional.of(dlqEntity));
            when(webhookService.retryDLQPostWebHook("https://example.com/ok", "{\"id\":1}"))
                    .thenReturn(new WebhookService.RetryDLQResult(true, null));
            when(eventProcessDlqRepository.areAllSuccessByProcessId(processId)).thenReturn(true);
            when(eventProcessRepository.findByEventId(processId)).thenReturn(Optional.of(parentProcess));

            DLQEventDto dto = new DLQEventDto(null, "https://example.com/ok", Instant.now(), "order_paid", "Previous error", "{\"id\":1}");
            dlqService.retryEventDLQ(dto, dlqId.toString());

            assertThat(dlqEntity.getStatus()).isEqualTo(DlqStatus.SUCCESS);
            assertThat(dlqEntity.getErrorMessage()).isNull();
            assertThat(parentProcess.getStatus()).isEqualTo(EventStatus.SUCCESS);
        }

        @Test
        @DisplayName("Should mark DLQ as SUCCESS but keep parent process unchanged if other DLQ items remain pending")
        void shouldNotMarkParentProcessSuccessWhenOtherDlqItemsPending() {
            UUID dlqId = UUID.randomUUID();
            UUID processId = UUID.randomUUID();

            EventProcessDlqEntity dlqEntity = new EventProcessDlqEntity(
                    dlqId, processId, DlqStatus.TO_PROCESS, "{\"id\":1}", "https://example.com/ok",
                    Instant.now(), "order_paid", 0, "Previous error"
            );

            when(eventProcessDlqRepository.findById(dlqId)).thenReturn(Optional.of(dlqEntity));
            when(webhookService.retryDLQPostWebHook("https://example.com/ok", "{\"id\":1}"))
                    .thenReturn(new WebhookService.RetryDLQResult(true, null));
            when(eventProcessDlqRepository.areAllSuccessByProcessId(processId)).thenReturn(false);

            DLQEventDto dto = new DLQEventDto(processId, "https://example.com/ok", Instant.now(), "order_paid", null, "{\"id\":1}");
            dlqService.retryEventDLQ(dto, dlqId.toString());

            assertThat(dlqEntity.getStatus()).isEqualTo(DlqStatus.SUCCESS);
            verifyNoInteractions(eventProcessRepository);
        }
    }

    @Nested
    @DisplayName("Tests for sendToRetryDLQ, sendAllToProcessToRetryDLQ & sendToRetryTopic helper")
    class DispatchRetryTests {

        @Test
        @DisplayName("sendToRetryTopic helper: should map entity to DLQEventDto and publish to eventDLQ-retry")
        void shouldSendEntityToRetryTopic() {
            UUID dlqId = UUID.randomUUID();
            UUID processId = UUID.randomUUID();
            Instant failedAt = Instant.parse("2026-12-12T12:00:00Z");
            EventProcessDlqEntity entity = new EventProcessDlqEntity(
                    dlqId, processId, DlqStatus.TO_PROCESS, "{\"k\":\"v\"}",
                    "https://example.com/hook", failedAt, "order_paid", 1, "500 Error"
            );

            ReflectionTestUtils.invokeMethod(dlqService, "sendToRetryTopic", entity);

            ArgumentCaptor<DLQEventDto> captor = ArgumentCaptor.forClass(DLQEventDto.class);
            verify(kafkaTemplate).send(eq(KafkaTopicConfig.EVENT_DLQ_RETRY), eq(dlqId.toString()), captor.capture());

            DLQEventDto sent = captor.getValue();
            assertThat(sent.getProcessId()).isEqualTo(processId);
            assertThat(sent.getUrl()).isEqualTo("https://example.com/hook");
            assertThat(sent.getFailedAt()).isEqualTo(failedAt);
            assertThat(sent.getType()).isEqualTo("order_paid");
            assertThat(sent.getErrorMessage()).isEqualTo("500 Error");
            assertThat(sent.getPayload()).isEqualTo("{\"k\":\"v\"}");
        }

        @Test
        @DisplayName("sendToRetryDLQ: should dispatch TO_PROCESS entity to retry topic")
        void shouldDispatchSingleDlqEntryToRetryTopic() {
            UUID dlqId = UUID.randomUUID();
            EventProcessDlqEntity entity = new EventProcessDlqEntity(
                    dlqId, UUID.randomUUID(), DlqStatus.TO_PROCESS, "{}", "https://example.com", Instant.now(), "order_paid", 0, "err"
            );
            when(eventProcessDlqRepository.findById(dlqId)).thenReturn(Optional.of(entity));

            dlqService.sendToRetryDLQ(dlqId);

            verify(kafkaTemplate).send(eq(KafkaTopicConfig.EVENT_DLQ_RETRY), eq(dlqId.toString()), any(DLQEventDto.class));
        }

        @Test
        @DisplayName("sendToRetryDLQ: should throw EntityNotFoundException when ID does not exist")
        void shouldThrowEntityNotFoundWhenDlqEntryMissing() {
            UUID missingId = UUID.randomUUID();
            when(eventProcessDlqRepository.findById(missingId)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> dlqService.sendToRetryDLQ(missingId))
                    .isInstanceOf(EntityNotFoundException.class)
                    .hasMessageContaining(missingId.toString());
            verifyNoInteractions(kafkaTemplate);
        }

        @Test
        @DisplayName("sendToRetryDLQ: should throw RuntimeException when status is already SUCCESS")
        void shouldThrowRuntimeExceptionWhenAlreadySuccess() {
            UUID dlqId = UUID.randomUUID();
            EventProcessDlqEntity entity = new EventProcessDlqEntity(
                    dlqId, UUID.randomUUID(), DlqStatus.SUCCESS, "{}", "https://example.com", Instant.now(), "order_paid", 1, null
            );
            when(eventProcessDlqRepository.findById(dlqId)).thenReturn(Optional.of(entity));

            assertThatThrownBy(() -> dlqService.sendToRetryDLQ(dlqId))
                    .isInstanceOf(RuntimeException.class);
            verifyNoInteractions(kafkaTemplate);
        }

        @Test
        @DisplayName("sendAllToProcessToRetryDLQ: should dispatch all pending TO_PROCESS items and return count")
        void shouldDispatchAllPendingItemsAndReturnCount() {
            EventProcessDlqEntity e1 = new EventProcessDlqEntity(
                    UUID.randomUUID(), UUID.randomUUID(), DlqStatus.TO_PROCESS, "{}", "https://a.com", Instant.now(), "t1", 0, "err"
            );
            EventProcessDlqEntity e2 = new EventProcessDlqEntity(
                    UUID.randomUUID(), UUID.randomUUID(), DlqStatus.TO_PROCESS, "{}", "https://b.com", Instant.now(), "t2", 1, "err"
            );
            when(eventProcessDlqRepository.findByStatus(DlqStatus.TO_PROCESS)).thenReturn(List.of(e1, e2));

            int count = dlqService.sendAllToProcessToRetryDLQ();

            assertThat(count).isEqualTo(2);
            verify(kafkaTemplate).send(eq(KafkaTopicConfig.EVENT_DLQ_RETRY), eq(e1.getId().toString()), any(DLQEventDto.class));
            verify(kafkaTemplate).send(eq(KafkaTopicConfig.EVENT_DLQ_RETRY), eq(e2.getId().toString()), any(DLQEventDto.class));
        }
    }

    @Nested
    @DisplayName("Tests for findAllPaginated and Specification predicate builder")
    class FindAllPaginatedTests {

        @Test
        @DisplayName("Should build predicates for all provided filters and return paginated result")
        @SuppressWarnings({"unchecked", "rawtypes"})
        void shouldBuildAllFilterPredicatesAndQueryRepository() {
            UUID processId = UUID.randomUUID();
            Instant start = Instant.parse("2026-12-01T00:00:00Z");
            Instant end = Instant.parse("2026-12-12T23:59:59Z");
            Pageable pageable = PageRequest.of(0, 20);

            Page<EventProcessDlqEntity> expectedPage = new PageImpl<>(List.of());
            when(eventProcessDlqRepository.findAll(any(Specification.class), eq(pageable))).thenReturn(expectedPage);

            Page<EventProcessDlqEntity> result = dlqService.findAllPaginated(
                    DlqStatus.TO_PROCESS, processId, "HTTPBIN.ORG", "order_paid", start, end, pageable
            );

            assertThat(result).isSameAs(expectedPage);

            ArgumentCaptor<Specification<EventProcessDlqEntity>> specCaptor = ArgumentCaptor.forClass(Specification.class);
            verify(eventProcessDlqRepository).findAll(specCaptor.capture(), eq(pageable));

            Root<EventProcessDlqEntity> root = mock(Root.class);
            CriteriaQuery<?> query = mock(CriteriaQuery.class);
            CriteriaBuilder cb = mock(CriteriaBuilder.class);

            Path statusPath = mock(Path.class);
            Path processIdPath = mock(Path.class);
            Path urlPath = mock(Path.class);
            Path typePath = mock(Path.class);
            Path failedAtPath = mock(Path.class);
            Expression<String> lowerUrlExpr = mock(Expression.class);
            Predicate p1 = mock(Predicate.class);
            Predicate p2 = mock(Predicate.class);
            Predicate p3 = mock(Predicate.class);
            Predicate p4 = mock(Predicate.class);
            Predicate p5 = mock(Predicate.class);
            Predicate p6 = mock(Predicate.class);
            Predicate combined = mock(Predicate.class);

            when(root.get("status")).thenReturn(statusPath);
            when(root.get("processId")).thenReturn(processIdPath);
            when(root.get("url")).thenReturn(urlPath);
            when(root.get("type")).thenReturn(typePath);
            when(root.get("failedAt")).thenReturn(failedAtPath);
            when(cb.lower(urlPath)).thenReturn(lowerUrlExpr);

            when(cb.equal(statusPath, DlqStatus.TO_PROCESS)).thenReturn(p1);
            when(cb.equal(processIdPath, processId)).thenReturn(p2);
            when(cb.like(lowerUrlExpr, "%httpbin.org%")).thenReturn(p3);
            when(cb.equal(typePath, "order_paid")).thenReturn(p4);
            when(cb.greaterThanOrEqualTo(failedAtPath, start)).thenReturn(p5);
            when(cb.lessThanOrEqualTo(failedAtPath, end)).thenReturn(p6);
            when(cb.and(any(Predicate[].class))).thenReturn(combined);

            Predicate built = specCaptor.getValue().toPredicate(root, query, cb);
            assertThat(built).isSameAs(combined);

            ArgumentCaptor<Predicate[]> predicatesCaptor = ArgumentCaptor.forClass(Predicate[].class);
            verify(cb).and(predicatesCaptor.capture());
            assertThat(predicatesCaptor.getValue()).containsExactly(p1, p2, p3, p4, p5, p6);
        }

        @Test
        @DisplayName("Should build empty conjunction predicate when all optional filters are null or blank")
        @SuppressWarnings("unchecked")
        void shouldIgnoreNullAndBlankFilters() {
            Pageable pageable = PageRequest.of(0, 10);
            when(eventProcessDlqRepository.findAll(any(Specification.class), eq(pageable))).thenReturn(Page.empty());

            dlqService.findAllPaginated(null, null, "   ", "", null, null, pageable);

            ArgumentCaptor<Specification<EventProcessDlqEntity>> specCaptor = ArgumentCaptor.forClass(Specification.class);
            verify(eventProcessDlqRepository).findAll(specCaptor.capture(), eq(pageable));

            Root<EventProcessDlqEntity> root = mock(Root.class);
            CriteriaQuery<?> query = mock(CriteriaQuery.class);
            CriteriaBuilder cb = mock(CriteriaBuilder.class);
            Predicate emptyAnd = mock(Predicate.class);
            when(cb.and(any(Predicate[].class))).thenReturn(emptyAnd);

            Predicate built = specCaptor.getValue().toPredicate(root, query, cb);
            assertThat(built).isSameAs(emptyAnd);

            ArgumentCaptor<Predicate[]> predicatesCaptor = ArgumentCaptor.forClass(Predicate[].class);
            verify(cb).and(predicatesCaptor.capture());
            assertThat(predicatesCaptor.getValue()).isEmpty();
            verifyNoInteractions(root);
        }
    }
}
