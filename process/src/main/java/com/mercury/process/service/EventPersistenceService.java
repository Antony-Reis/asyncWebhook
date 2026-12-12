package com.mercury.process.service;

import com.mercury.process.database.model.EventProcessEntity;
import com.mercury.process.database.model.EventStatus;
import com.mercury.process.database.repository.EventProcessRepository;
import com.mercury.process.utils.DebeziumOutboxEventDto;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;

import java.time.Instant;
import java.util.UUID;

@Service
public class EventPersistenceService {
    private final EventProcessRepository eventProcessRepository;

    public EventPersistenceService(EventProcessRepository eventProcessRepository) {
        this.eventProcessRepository = eventProcessRepository;
    }

    @Transactional
    public void saveProcessEntity(UUID eventId, DebeziumOutboxEventDto eventDto, JsonNode payload) {
        EventProcessEntity eventEntity = new EventProcessEntity(
                eventId,
                EventStatus.PROCESSING,
                payload.toString(),
                eventDto.toJson(),
                Instant.now()
        );
        eventProcessRepository.saveAndFlush(eventEntity);
    }
}