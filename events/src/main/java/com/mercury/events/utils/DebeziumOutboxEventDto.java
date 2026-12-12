package com.mercury.events.utils;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import tools.jackson.databind.JsonNode;

import java.util.Objects;

@JsonIgnoreProperties(ignoreUnknown = true)
public class DebeziumOutboxEventDto {

    @JsonProperty("type")
    private String type;

    @JsonProperty("payload")
    private JsonNode payload;

    public DebeziumOutboxEventDto() {
    }

    public DebeziumOutboxEventDto(String type, JsonNode payload) {
        this.type = type;
        this.payload = payload;
    }

    public String getType() {
        return type;
    }

    public void setType(String type) {
        this.type = type;
    }

    public JsonNode getPayload() {
        return payload;
    }

    public void setPayload(JsonNode payload) {
        this.payload = payload;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        DebeziumOutboxEventDto that = (DebeziumOutboxEventDto) o;
        return Objects.equals(type, that.type) && Objects.equals(payload, that.payload);
    }

    @Override
    public int hashCode() {
        return Objects.hash(type, payload);
    }

    @Override
    public String toString() {
        return "DebeziumOutboxEventDto{" +
                "type='" + type + '\'' +
                ", payload=" + payload +
                '}';
    }
}
