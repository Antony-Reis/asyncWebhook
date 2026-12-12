package com.mercury.events.service;

import com.mercury.events.db.entity.EventEntity;
import com.mercury.events.db.entity.OutboxEventEntity;
import com.mercury.events.db.repository.EventRepository;
import com.mercury.events.db.repository.OutboxEventRepository;
import com.mercury.events.exception.ResourceNotFoundException;
import com.mercury.events.utils.EventInputDto;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("EventsService & Helpers - Complete Unit Tests")
class EventsServiceTest {

    @Mock
    private EventRepository eventRepository;

    @Mock
    private OutboxEventRepository outboxEventRepository;

    @InjectMocks
    private EventsService eventsService;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Nested
    @DisplayName("Tests for EventInputDto helper conversion methods")
    class DtoHelperTests {

        @Test
        @DisplayName("toEntity and toOutboxEntity should normalize event_type to lowercase and serialize payload")
        void shouldConvertDtoToEventAndOutboxEntities() {
            JsonNode payloadNode = objectMapper.readTree("{\"orderId\":123}");
            EventInputDto inputDto = new EventInputDto("ORDER_COMPLETED", payloadNode);

            EventEntity eventEntity = inputDto.toEntity();
            OutboxEventEntity outboxEntity = inputDto.toOutboxEntity();

            assertThat(eventEntity.getEventType()).isEqualTo("order_completed");
            assertThat(eventEntity.getPayload()).isEqualTo("{\"orderId\":123}");

            assertThat(outboxEntity.getType()).isEqualTo("order_completed");
            assertThat(outboxEntity.getPayload()).isEqualTo("{\"orderId\":123}");
        }
    }

    @Nested
    @DisplayName("Tests for createAndProduceEvent")
    class CreateAndProduceEventTests {

        @Test
        @DisplayName("Constructor: should construct OutboxEventEntity correctly from EventInputDto with lowercase type")
        void shouldConstructOutboxEventEntityFromDto() {
            JsonNode payloadNode = objectMapper.readTree("{\"orderId\":123}");
            EventInputDto inputDto = new EventInputDto("ORDER_COMPLETED", payloadNode);

            OutboxEventEntity entity = new OutboxEventEntity(inputDto);

            assertThat(entity.getType()).isEqualTo("order_completed");
            assertThat(entity.getPayload()).isEqualTo("{\"orderId\":123}");
        }

        @Test
        @DisplayName("Success: should save EventEntity, create OutboxEventEntity and return saved event")
        void shouldCreateAndProduceEventSuccessfully() {
            JsonNode payloadNode = objectMapper.readTree("{\"username\":\"alice\"}");
            EventInputDto inputDto = new EventInputDto("USER_REGISTERED", payloadNode);

            UUID generatedId = UUID.randomUUID();
            OffsetDateTime now = OffsetDateTime.now();
            EventEntity savedEntity = new EventEntity(generatedId, "USER_REGISTERED", now, "{\"username\":\"alice\"}");
            when(eventRepository.save(any(EventEntity.class))).thenReturn(savedEntity);

            OutboxEventEntity savedOutbox = new OutboxEventEntity(UUID.randomUUID(), "USER_REGISTERED", "{\"username\":\"alice\"}", now);
            when(outboxEventRepository.save(any(OutboxEventEntity.class))).thenReturn(savedOutbox);

            EventEntity result = eventsService.createAndProduceEvent(inputDto);

            assertThat(result).isNotNull();
            assertThat(result.getId()).isEqualTo(generatedId);
            assertThat(result.getEventType()).isEqualTo("user_registered");
            assertThat(result.getPayload()).isEqualTo("{\"username\":\"alice\"}");

            ArgumentCaptor<EventEntity> eventCaptor = ArgumentCaptor.forClass(EventEntity.class);
            verify(eventRepository, times(1)).save(eventCaptor.capture());
            assertThat(eventCaptor.getValue().getEventType()).isEqualTo("user_registered");
            assertThat(eventCaptor.getValue().getPayload()).isEqualTo("{\"username\":\"alice\"}");

            ArgumentCaptor<OutboxEventEntity> outboxCaptor = ArgumentCaptor.forClass(OutboxEventEntity.class);
            verify(outboxEventRepository, times(1)).save(outboxCaptor.capture());

            OutboxEventEntity capturedOutbox = outboxCaptor.getValue();
            assertThat(capturedOutbox.getType()).isEqualTo("user_registered");
            assertThat(capturedOutbox.getPayload()).isEqualTo("{\"username\":\"alice\"}");
        }

        @Test
        @DisplayName("Error: should throw exception and not create OutboxEvent when EventRepository fails")
        void shouldFailWhenEventRepositoryThrowsException() {
            JsonNode payloadNode = objectMapper.readTree("{\"username\":\"alice\"}");
            EventInputDto inputDto = new EventInputDto("USER_REGISTERED", payloadNode);

            when(eventRepository.save(any(EventEntity.class)))
                    .thenThrow(new RuntimeException("Database connection failure"));

            assertThatThrownBy(() -> eventsService.createAndProduceEvent(inputDto))
                    .isInstanceOf(RuntimeException.class)
                    .hasMessageContaining("Database connection failure");

            verify(eventRepository, times(1)).save(any(EventEntity.class));
            verifyNoInteractions(outboxEventRepository);
        }

        @Test
        @DisplayName("Error: should throw exception when OutboxEventRepository fails")
        void shouldFailWhenOutboxRepositoryThrowsException() {
            JsonNode payloadNode = objectMapper.readTree("{\"username\":\"alice\"}");
            EventInputDto inputDto = new EventInputDto("USER_REGISTERED", payloadNode);

            EventEntity savedEntity = new EventEntity(UUID.randomUUID(), "USER_REGISTERED", OffsetDateTime.now(), "{\"username\":\"alice\"}");
            when(eventRepository.save(any(EventEntity.class))).thenReturn(savedEntity);

            when(outboxEventRepository.save(any(OutboxEventEntity.class)))
                    .thenThrow(new RuntimeException("Outbox persistence failure"));

            assertThatThrownBy(() -> eventsService.createAndProduceEvent(inputDto))
                    .isInstanceOf(RuntimeException.class)
                    .hasMessageContaining("Outbox persistence failure");

            verify(eventRepository, times(1)).save(any(EventEntity.class));
            verify(outboxEventRepository, times(1)).save(any(OutboxEventEntity.class));
        }
    }

    @Nested
    @DisplayName("Tests for findById")
    class FindByIdTests {

        @Test
        @DisplayName("Success: should return event when found by id")
        void shouldReturnEventWhenFoundById() {
            UUID id = UUID.randomUUID();
            EventEntity existing = new EventEntity(id, "ORDER_CREATED", OffsetDateTime.now(), "{\"amount\":100}");
            when(eventRepository.findById(id)).thenReturn(Optional.of(existing));

            EventEntity result = eventsService.findById(id);

            assertThat(result).isNotNull();
            assertThat(result.getId()).isEqualTo(id);
            assertThat(result.getEventType()).isEqualTo("order_created");
            verify(eventRepository, times(1)).findById(id);
        }

        @Test
        @DisplayName("Error: should throw ResourceNotFoundException when id does not exist")
        void shouldThrowResourceNotFoundExceptionWhenIdDoesNotExist() {
            UUID nonExistentId = UUID.randomUUID();
            when(eventRepository.findById(nonExistentId)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> eventsService.findById(nonExistentId))
                    .isInstanceOf(ResourceNotFoundException.class)
                    .hasMessageContaining("Event not found with id: " + nonExistentId);

            verify(eventRepository, times(1)).findById(nonExistentId);
        }
    }

    @Nested
    @DisplayName("Tests for getEvents (pageable)")
    class GetEventsTests {

        @Test
        @DisplayName("Success: should trim and lowercase eventType when eventType is provided")
        void shouldFilterByNormalizedEventTypeWhenProvided() {
            EventEntity event = new EventEntity(UUID.randomUUID(), "PAYMENT_PROCESSED", OffsetDateTime.now(), "{\"paid\":true}");
            Page<EventEntity> pageResult = new PageImpl<>(List.of(event));

            when(eventRepository.findByEventType(eq("payment_processed"), any(Pageable.class))).thenReturn(pageResult);

            Page<EventEntity> result = eventsService.getEvents("  PAYMENT_PROCESSED  ", 0, 10);

            assertThat(result).isNotNull();
            assertThat(result.getContent()).hasSize(1);
            assertThat(result.getContent().get(0).getEventType()).isEqualTo("payment_processed");

            ArgumentCaptor<Pageable> captor = ArgumentCaptor.forClass(Pageable.class);
            verify(eventRepository, times(1)).findByEventType(eq("payment_processed"), captor.capture());
            assertThat(captor.getValue().getPageNumber()).isEqualTo(0);
            assertThat(captor.getValue().getPageSize()).isEqualTo(10);
            verify(eventRepository, never()).findAll(any(Pageable.class));
        }

        @Test
        @DisplayName("Success: should return all events when eventType is null")
        void shouldReturnAllEventsWhenEventTypeIsNull() {
            EventEntity event = new EventEntity(UUID.randomUUID(), "DEFAULT", OffsetDateTime.now(), "{}");
            Page<EventEntity> pageResult = new PageImpl<>(List.of(event));

            when(eventRepository.findAll(any(Pageable.class))).thenReturn(pageResult);

            Page<EventEntity> result = eventsService.getEvents(null, 1, 15);

            assertThat(result).isNotNull();
            assertThat(result.getContent()).hasSize(1);

            ArgumentCaptor<Pageable> captor = ArgumentCaptor.forClass(Pageable.class);
            verify(eventRepository, times(1)).findAll(captor.capture());
            assertThat(captor.getValue().getPageNumber()).isEqualTo(1);
            assertThat(captor.getValue().getPageSize()).isEqualTo(15);
            verify(eventRepository, never()).findByEventType(anyString(), any(Pageable.class));
        }

        @Test
        @DisplayName("Success: should return all events when eventType is blank")
        void shouldReturnAllEventsWhenEventTypeIsBlank() {
            when(eventRepository.findAll(any(Pageable.class))).thenReturn(Page.empty());

            Page<EventEntity> result = eventsService.getEvents("   ", 0, 20);

            assertThat(result).isNotNull();
            verify(eventRepository, times(1)).findAll(any(Pageable.class));
            verify(eventRepository, never()).findByEventType(anyString(), any(Pageable.class));
        }

        @Test
        @DisplayName("Validation: should clamp negative page to 0 and cap size to 100")
        void shouldClampPageAndSizeLimits() {
            when(eventRepository.findAll(any(Pageable.class))).thenReturn(Page.empty());

            eventsService.getEvents(null, -5, 250);

            ArgumentCaptor<Pageable> captor = ArgumentCaptor.forClass(Pageable.class);
            verify(eventRepository).findAll(captor.capture());
            Pageable captured = captor.getValue();
            assertThat(captured.getPageNumber()).isEqualTo(0);
            assertThat(captured.getPageSize()).isEqualTo(100);
        }

        @Test
        @DisplayName("Validation: should clamp size below 1 to 1")
        void shouldClampSizeBelowOneToOne() {
            when(eventRepository.findAll(any(Pageable.class))).thenReturn(Page.empty());

            eventsService.getEvents(null, 0, 0);

            ArgumentCaptor<Pageable> captor = ArgumentCaptor.forClass(Pageable.class);
            verify(eventRepository).findAll(captor.capture());
            assertThat(captor.getValue().getPageSize()).isEqualTo(1);
        }
    }

    @Nested
    @DisplayName("Tests for repository delegation methods")
    class DelegationMethodsTests {

        @Test
        @DisplayName("Success: findAll delegation")
        void shouldDelegateFindAll() {
            Pageable pageable = PageRequest.of(0, 10);
            when(eventRepository.findAll(pageable)).thenReturn(Page.empty());

            Page<EventEntity> result = eventsService.findAll(pageable);

            assertThat(result).isEmpty();
            verify(eventRepository, times(1)).findAll(pageable);
        }

        @Test
        @DisplayName("Success: findByEventType trims and lowercases before delegating")
        void shouldDelegateFindByEventTypeWithNormalizedValue() {
            Pageable pageable = PageRequest.of(0, 10);
            when(eventRepository.findByEventType("my_type", pageable)).thenReturn(Page.empty());

            Page<EventEntity> result = eventsService.findByEventType("  MY_TYPE  ", pageable);

            assertThat(result).isEmpty();
            verify(eventRepository, times(1)).findByEventType("my_type", pageable);
        }
    }
}
