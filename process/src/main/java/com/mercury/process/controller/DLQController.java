package com.mercury.process.controller;

import com.mercury.process.database.model.DlqStatus;
import com.mercury.process.database.model.EventProcessDlqEntity;
import com.mercury.process.service.DLQService;
import jakarta.persistence.EntityNotFoundException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/dlq")
public class DLQController {

    private final DLQService dlqService;

    public DLQController(DLQService dlqService) {
        this.dlqService = dlqService;
    }

    @GetMapping
    public ResponseEntity<Page<EventProcessDlqEntity>> findAllPageable(
            @RequestParam(required = false) DlqStatus status,
            @RequestParam(required = false) UUID processId,
            @RequestParam(required = false) String url,
            @RequestParam(required = false) String type,
            @RequestParam(required = false) Instant failedAtStart,
            @RequestParam(required = false) Instant failedAtEnd,
            @PageableDefault(sort = "failedAt", direction = Sort.Direction.DESC) Pageable pageable
    ) {
        return ResponseEntity.ok(
                dlqService.findAllPaginated(status, processId, url, type, failedAtStart, failedAtEnd, pageable)
        );
    }

    @PostMapping("/{id}/retry")
    public ResponseEntity<Void> retryById(@PathVariable UUID id) {
        dlqService.sendToRetryDLQ(id);
        return ResponseEntity.accepted().build();
    }

    @PostMapping("/retry")
    public ResponseEntity<Map<String, Integer>> retryAllToProcess() {
        int dispatched = dlqService.sendAllToProcessToRetryDLQ();
        return ResponseEntity.accepted().body(Map.of("dispatched", dispatched));
    }

    @ExceptionHandler(EntityNotFoundException.class)
    public ResponseEntity<Void> handleNotFound() {
        return ResponseEntity.notFound().build();
    }
}
