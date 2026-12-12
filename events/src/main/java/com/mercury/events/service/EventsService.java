package com.mercury.events.service;

import com.mercury.events.db.entity.EventEntity;
import com.mercury.events.db.entity.OutboxEventEntity;
import com.mercury.events.db.repository.EventRepository;
import com.mercury.events.db.repository.OutboxEventRepository;
import com.mercury.events.exception.ResourceNotFoundException;
import com.mercury.events.utils.EventInputDto;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
public class EventsService {

    private static final int MAX_PAGE_SIZE = 100;

    private final EventRepository eventRepository;
    private final OutboxEventRepository outboxEventRepository;

    public EventsService(EventRepository eventRepository, OutboxEventRepository outboxEventRepository) {
        this.eventRepository = eventRepository;
        this.outboxEventRepository = outboxEventRepository;
    }

    // topics: outbox.event.<type> (via Debezium EventRouter) and events_cdc.public.events
    @Transactional
    public EventEntity createAndProduceEvent(EventInputDto body) {
        EventEntity event = eventRepository.save(new EventEntity(body));
        OutboxEventEntity outboxEvent = new OutboxEventEntity(body);
        outboxEventRepository.save(outboxEvent);
        return event;
    }

    @Transactional(readOnly = true)
    public Page<EventEntity> getEvents(String eventType, int page, int size) {
        int validPage = Math.max(0, page);
        int validSize = Math.clamp(size, 1, MAX_PAGE_SIZE);
        return getEvents(eventType, PageRequest.of(validPage, validSize));
    }

    @Transactional(readOnly = true)
    public Page<EventEntity> getEvents(String eventType, Pageable pageable) {
        if (eventType != null && !eventType.isBlank()) {
            return eventRepository.findByEventType(eventType.trim().toLowerCase(java.util.Locale.ROOT), pageable);
        }
        return eventRepository.findAll(pageable);
    }

    @Transactional(readOnly = true)
    public EventEntity findById(UUID id) {
        return eventRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Event not found with id: " + id));
    }

    @Transactional(readOnly = true)
    public Page<EventEntity> findAll(Pageable pageable) {
        return eventRepository.findAll(pageable);
    }

    @Transactional(readOnly = true)
    public Page<EventEntity> findByEventType(String eventType, Pageable pageable) {
        return eventRepository.findByEventType(eventType.trim().toLowerCase(java.util.Locale.ROOT), pageable);
    }
}
