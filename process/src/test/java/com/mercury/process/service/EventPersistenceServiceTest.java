package com.mercury.process.service;

import com.mercury.process.database.model.EventProcessEntity;
import com.mercury.process.database.model.EventStatus;
import com.mercury.process.database.repository.EventProcessRepository;
import com.mercury.process.utils.DebeziumOutboxEventDto;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
@DisplayName("EventPersistenceService & DebeziumOutboxEventDto Helper - Unit Tests")
class EventPersistenceServiceTest {

    @Mock
    private EventProcessRepository eventProcessRepository;

    @InjectMocks
    private EventPersistenceService eventPersistenceService;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    @DisplayName("saveProcessEntity should persist and flush EventProcessEntity with PROCESSING status and serialized original event")
    void shouldSaveAndFlushEventProcessEntity() {
        UUID eventId = UUID.randomUUID();
        JsonNode payload = objectMapper.readTree("{\"userId\":99,\"active\":true}");
        DebeziumOutboxEventDto eventDto = new DebeziumOutboxEventDto("user_created", payload);

        eventPersistenceService.saveProcessEntity(eventId, eventDto, payload);

        ArgumentCaptor<EventProcessEntity> captor = ArgumentCaptor.forClass(EventProcessEntity.class);
        verify(eventProcessRepository).saveAndFlush(captor.capture());

        EventProcessEntity saved = captor.getValue();
        assertThat(saved.getEventId()).isEqualTo(eventId);
        assertThat(saved.getStatus()).isEqualTo(EventStatus.PROCESSING);
        assertThat(saved.getPayload()).isEqualTo("{\"userId\":99,\"active\":true}");
        assertThat(saved.getOriginalEvent()).isEqualTo(eventDto.toJson());
        assertThat(saved.getReceivedAt()).isNotNull();

        JsonNode originalJson = objectMapper.readTree(saved.getOriginalEvent());
        assertThat(originalJson.get("type").asText()).isEqualTo("user_created");
        assertThat(originalJson.get("payload").get("userId").asInt()).isEqualTo(99);
    }
}
