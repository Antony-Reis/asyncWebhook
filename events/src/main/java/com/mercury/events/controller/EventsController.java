package com.mercury.events.controller;

import com.mercury.events.db.entity.EventEntity;
import com.mercury.events.service.EventsService;
import com.mercury.events.utils.EventInputDto;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/v1/events")
public class EventsController {

    private final EventsService eventsService;

    public EventsController(EventsService eventsService) {
        this.eventsService = eventsService;
    }

    @PostMapping
    public ResponseEntity<EventEntity> createEvent(@Valid @RequestBody EventInputDto body) {
        return ResponseEntity.status(HttpStatus.CREATED).body(eventsService.createAndProduceEvent(body));
    }

    @GetMapping
    public ResponseEntity<Page<EventEntity>> getEvents(
            @RequestParam(required = false) String eventType,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return ResponseEntity.ok(eventsService.getEvents(eventType, page, size));
    }

    @GetMapping("/{id}")
    public ResponseEntity<EventEntity> getEventById(@PathVariable UUID id) {
        return ResponseEntity.ok(eventsService.findById(id));
    }
}
