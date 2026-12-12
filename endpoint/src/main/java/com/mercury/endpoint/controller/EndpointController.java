package com.mercury.endpoint.controller;

import com.mercury.endpoint.database.model.EndpointEntity;
import com.mercury.endpoint.service.EndpointService;
import com.mercury.endpoint.utils.EndpointDto;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.URI;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/v1/endpoints")
public class EndpointController {

    private final EndpointService endpointService;

    public EndpointController(EndpointService endpointService) {
        this.endpointService = endpointService;
    }

    /**
     * Creates a new Endpoint with request body validation (@Valid).
     * Returns HTTP 201 Created with Location header of the created resource.
     */
    @PostMapping
    public ResponseEntity<EndpointEntity> create(
            @Valid @RequestBody EndpointDto dto,
            UriComponentsBuilder uriBuilder) {
        EndpointEntity created = endpointService.create(dto);
        URI uri = uriBuilder.path("/endpoints/{id}").buildAndExpand(created.getId()).toUri();
        return ResponseEntity.created(uri).body(created);
    }

    /**
     * Returns a paginated list of endpoints.
     * If the 'active' parameter is specified, filters by status (true = active, false = trash).
     * If omitted, returns active endpoints.
     */
    @GetMapping
    public ResponseEntity<Page<EndpointEntity>> findAll(
            @RequestParam(required = false) Boolean active,
            Pageable pageable) {
        Page<EndpointEntity> result = (active != null)
                ? endpointService.findAll(pageable, active)
                : endpointService.findAll(pageable);
        return ResponseEntity.ok(result);
    }

    /**
     * Returns a paginated list of trash endpoints (soft-deleted).
     */
    @GetMapping("/trash")
    public ResponseEntity<Page<EndpointEntity>> findTrash(Pageable pageable) {
        return ResponseEntity.ok(endpointService.findTrash(pageable));
    }

    /**
     * Returns a list containing only URLs of active endpoints that have the specified event in subscribedEvents.
     * Supports:
     * - GET /endpoints/by-event?event=USER_CREATED
     * - GET /endpoints/urls?event=USER_CREATED
     */
    @GetMapping({"/by-event", "/urls"})
    public ResponseEntity<List<String>> findUrlsBySubscribedEvent(
            @RequestParam(required = false) String event) {
        if (event == null || event.isBlank()) {
            return ResponseEntity.badRequest().build();
        }
        List<String> urls = endpointService.findUrlsBySubscribedEvent(event);
        return ResponseEntity.ok(urls);
    }

    /**
     * Returns a list containing only URLs of active endpoints that have the specified event via path variable.
     * Example: GET /endpoints/by-event/USER_CREATED
     */
    @GetMapping("/by-event/{event}")
    public ResponseEntity<List<String>> findUrlsBySubscribedEventPath(
            @PathVariable String event) {
        if (event == null || event.isBlank()) {
            return ResponseEntity.badRequest().build();
        }
        List<String> urls = endpointService.findUrlsBySubscribedEvent(event);
        return ResponseEntity.ok(urls);
    }

    /**
     * Finds an endpoint by its ID.
     */
    @GetMapping("/{id}")
    public ResponseEntity<EndpointEntity> findById(@PathVariable Long id) {
        return ResponseEntity.ok(endpointService.findById(id));
    }

    /**
     * Updates existing endpoint data with request body validation (@Valid).
     */
    @PutMapping("/{id}")
    public ResponseEntity<EndpointEntity> update(
            @PathVariable Long id,
            @Valid @RequestBody EndpointDto dto) {
        EndpointEntity updated = endpointService.update(id, dto);
        return ResponseEntity.ok(updated);
    }

    /**
     * Smart deletion:
     * - If active: moves to trash (safe delete).
     * - If already in trash: permanently deletes (hard delete).
     */
    @DeleteMapping("/{id}")
    public ResponseEntity<Map<String, Object>> delete(@PathVariable Long id) {
        boolean movedToTrash = endpointService.delete(id);
        if (movedToTrash) {
            return ResponseEntity.ok(Map.of(
                    "message", "Endpoint moved to trash successfully.",
                    "active", false
            ));
        } else {
            return ResponseEntity.ok(Map.of(
                    "message", "Endpoint permanently deleted from database."
            ));
        }
    }

    /**
     * Restores an endpoint from the trash back to active status.
     */
    @PatchMapping("/{id}/restore")
    public ResponseEntity<EndpointEntity> restoreFromTrash(@PathVariable Long id) {
        EndpointEntity restored = endpointService.restoreFromTrash(id);
        return ResponseEntity.ok(restored);
    }

    /**
     * Permanently deletes an endpoint from the database (direct hard delete).
     */
    @DeleteMapping("/{id}/hard")
    public ResponseEntity<Void> hardDelete(@PathVariable Long id) {
        endpointService.hardDelete(id);
        return ResponseEntity.noContent().build();
    }
}
