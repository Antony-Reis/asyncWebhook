package com.mercury.process.utils;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

public class DLQEventDto {

    private UUID processId;
    private String url;
    private Instant failedAt;
    private String type;
    private String errorMessage;
    private String payload;

    public DLQEventDto() {
    }

    public DLQEventDto(UUID processId, String url, Instant failedAt, String type) {
        this(processId, url, failedAt, type, null, null);
    }

    public DLQEventDto(UUID processId, String url, Instant failedAt, String type, String errorMessage) {
        this(processId, url, failedAt, type, errorMessage, null);
    }

    public DLQEventDto(UUID processId, String url, Instant failedAt, String type, String errorMessage, String payload) {
        this.processId = processId;
        this.url = url;
        this.failedAt = failedAt;
        this.type = type;
        this.errorMessage = errorMessage;
        this.payload = payload;
    }

    public UUID getProcessId() {
        return processId;
    }

    public void setProcessId(UUID processId) {
        this.processId = processId;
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

    public String getErrorMessage() {
        return errorMessage;
    }

    public void setErrorMessage(String errorMessage) {
        this.errorMessage = errorMessage;
    }

    public String getPayload() {
        return payload;
    }

    public void setPayload(String payload) {
        this.payload = payload;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        DLQEventDto that = (DLQEventDto) o;
        return Objects.equals(processId, that.processId)
                && Objects.equals(url, that.url)
                && Objects.equals(failedAt, that.failedAt)
                && Objects.equals(type, that.type)
                && Objects.equals(errorMessage, that.errorMessage)
                && Objects.equals(payload, that.payload);
    }

    @Override
    public int hashCode() {
        return Objects.hash(processId, url, failedAt, type, errorMessage, payload);
    }

    @Override
    public String toString() {
        return "DLQEventDto{" +
                "processId=" + processId +
                ", url='" + url + '\'' +
                ", failedAt=" + failedAt +
                ", type='" + type + '\'' +
                ", errorMessage='" + errorMessage + '\'' +
                ", payload='" + payload + '\'' +
                '}';
    }
}
