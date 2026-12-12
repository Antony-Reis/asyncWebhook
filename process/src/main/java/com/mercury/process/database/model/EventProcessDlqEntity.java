package com.mercury.process.database.model;

import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

@Entity
@Table(name = "event_process_dlq", indexes = {
        @Index(name = "idx_event_process_dlq_process_id", columnList = "process_id"),
        @Index(name = "idx_event_process_dlq_status", columnList = "status"),
        @Index(name = "idx_event_process_dlq_failed_at", columnList = "failed_at")
})
public class EventProcessDlqEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", updatable = false, nullable = false)
    private UUID id;

    @Column(name = "process_id", nullable = false)
    private UUID processId;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 30)
    private DlqStatus status = DlqStatus.TO_PROCESS;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "payload", columnDefinition = "jsonb", nullable = false)
    private String payload;

    @Column(name = "url", columnDefinition = "text")
    private String url;

    @Column(name = "failed_at", nullable = false)
    private Instant failedAt;

    @Column(name = "type", nullable = false)
    private String type;

    @Column(name = "attempts", nullable = false)
    private Integer attempts = 0;

    @Column(name = "error_message", columnDefinition = "text")
    private String errorMessage;

    public EventProcessDlqEntity() {
    }

    public EventProcessDlqEntity(UUID id, UUID processId, String url, Instant failedAt, String type) {
        this(id, processId, DlqStatus.TO_PROCESS, null, url, failedAt, type, 0, null);
    }

    public EventProcessDlqEntity(UUID id, UUID processId, String url, Instant failedAt,
                                 String type, String errorMessage) {
        this(id, processId, DlqStatus.TO_PROCESS, null, url, failedAt, type, 0, errorMessage);
    }

    public EventProcessDlqEntity(UUID id, UUID processId, String url, Instant failedAt,
                                 String type, Integer attempts, String errorMessage) {
        this(id, processId, DlqStatus.TO_PROCESS, null, url, failedAt, type, attempts, errorMessage);
    }

    public EventProcessDlqEntity(UUID id, UUID processId, DlqStatus status, String payload, String url,
                                 Instant failedAt, String type, Integer attempts, String errorMessage) {
        this.id = id;
        this.processId = processId;
        this.status = status != null ? status : DlqStatus.TO_PROCESS;
        this.payload = payload;
        this.url = url;
        this.failedAt = failedAt;
        this.type = type;
        this.attempts = attempts != null ? attempts : 0;
        this.errorMessage = errorMessage;
    }

    @PrePersist
    protected void onCreate() {
        if (this.failedAt == null) {
            this.failedAt = Instant.now();
        }
        if (this.attempts == null) {
            this.attempts = 0;
        }
        if (this.status == null) {
            this.status = DlqStatus.TO_PROCESS;
        }
    }

    public UUID getId() {
        return id;
    }

    public void setId(UUID id) {
        this.id = id;
    }

    public UUID getProcessId() {
        return processId;
    }

    public void setProcessId(UUID processId) {
        this.processId = processId;
    }

    public DlqStatus getStatus() {
        return status;
    }

    public void setStatus(DlqStatus status) {
        this.status = status;
    }

    public String getPayload() {
        return payload;
    }

    public void setPayload(String payload) {
        this.payload = payload;
    }

    public String getUrl() {
        return url;
    }

    public void setUrl(String url) {
        this.url = url;
    }

    public Instant getFailedAt() {
        return failedAt;
    }

    public void setFailedAt(Instant failedAt) {
        this.failedAt = failedAt;
    }

    public String getType() {
        return type;
    }

    public void setType(String type) {
        this.type = type;
    }

    public Integer getAttempts() {
        return attempts;
    }

    public void setAttempts(Integer attempts) {
        this.attempts = attempts;
    }

    public String getErrorMessage() {
        return errorMessage;
    }

    public void setErrorMessage(String errorMessage) {
        this.errorMessage = errorMessage;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        EventProcessDlqEntity that = (EventProcessDlqEntity) o;
        return Objects.equals(id, that.id);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id);
    }

    @Override
    public String toString() {
        return "EventProcessDlq{" +
                "id=" + id +
                ", processId=" + processId +
                ", status=" + status +
                ", url=" + url +
                ", failedAt=" + failedAt +
                ", type=" + type +
                ", attempts=" + attempts +
                ", errorMessage=" + errorMessage +
                '}';
    }
}
