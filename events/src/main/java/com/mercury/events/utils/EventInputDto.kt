package com.mercury.events.utils

import com.fasterxml.jackson.annotation.JsonProperty
import com.mercury.events.db.entity.EventEntity
import com.mercury.events.db.entity.OutboxEventEntity
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.NotNull
import jakarta.validation.constraints.Size
import tools.jackson.databind.JsonNode

data class EventInputDto(
    @field:NotBlank(message = "event_type is required and cannot be blank")
    @field:Size(max = 100, message = "event_type cannot exceed 100 characters")
    @JsonProperty("event_type")
    val event_type: String,

    @field:NotNull(message = "payload is required and cannot be null")
    val payload: JsonNode
) {
    fun toEntity(): EventEntity {
        return EventEntity(this)
    }

    fun toOutboxEntity(): OutboxEventEntity {
        return OutboxEventEntity(this)
    }
}
