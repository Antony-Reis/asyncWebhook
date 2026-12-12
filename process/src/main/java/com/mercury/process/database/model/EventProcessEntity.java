package com.mercury.process.database.model;

import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

@Entity
@Table(name = "event_process", indexes = {
        @Index(name = "idx_event_process_event_id", columnList = "event_id"),
        @Index(name = "idx_event_process_status", columnList = "status"),
        @Index(name = "idx_event_process_received_at", columnList = "received_at")
})
public class EventProcessEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", updatable = false, nullable = false)
    private UUID id;

    @Column(name = "event_id", nullable = false, unique = true)
    private UUID eventId;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 30)
    private EventStatus status = EventStatus.PROCESSING;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "payload", columnDefinition = "jsonb", nullable = false)
    private String payload;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "original_event", columnDefinition = "jsonb", nullable = false)
    private String originalEvent;

    @Column(name = "received_at", nullable = false)
    private Instant receivedAt;

    public EventProcessEntity() {
    }

    public EventProcessEntity(UUID eventId, EventStatus status, String payload,
                              String originalEvent, Instant receivedAt) {
        this.eventId = eventId;
        this.status = status != null ? status : EventStatus.PROCESSING;
        this.payload = payload;
        this.originalEvent = originalEvent;
        this.receivedAt = receivedAt;
    }

    @PrePersist
    protected void onCreate() {
        Instant now = Instant.now();
        if (this.receivedAt == null) {
            this.receivedAt = now;
        }
        if (this.status == null) {
            this.status = EventStatus.PROCESSING;
        }
    }

    public UUID getId() {
        return id;
    }

    public void setId(UUID id) {
        this.id = id;
    }

    public UUID getEventId() {
        return eventId;
    }

    public void setEventId(UUID eventId) {
        this.eventId = eventId;
    }

    public EventStatus getStatus() {
        return status;
    }

    public void setStatus(EventStatus status) {
        this.status = status;
    }

    public String getPayload() {
        return payload;
    }

    public void setPayload(String payload) {
        this.payload = payload;
    }

    public String getOriginalEvent() {
        return originalEvent;
    }

    public void setOriginalEvent(String originalEvent) {
        this.originalEvent = originalEvent;
    }

    public Instant getReceivedAt() {
        return receivedAt;
    }

    public void setReceivedAt(Instant receivedAt) {
        this.receivedAt = receivedAt;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        EventProcessEntity that = (EventProcessEntity) o;
        return Objects.equals(id, that.id);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id);
    }

    @Override
    public String toString() {
        return "EventProcess{" +
                "id=" + id +
                ", eventId=" + eventId +
                ", status=" + status +
                ", receivedAt=" + receivedAt +
                '}';
    }
}
