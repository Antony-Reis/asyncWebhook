package com.mercury.endpoint.utils

import com.mercury.endpoint.database.model.EndpointEntity
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size
import java.util.Objects

class EndpointDto {

    @field:NotBlank(message = "A URL não pode estar em branco")
    @field:Size(max = 300, message = "A URL deve ter no máximo 300 caracteres")
    var url: String = ""

    @field:Size(max = 100, message = "O nome deve ter no máximo 100 caracteres")
    var name: String? = null

    var subscribedEvents: List<String> = emptyList()

    constructor()

    constructor(url: String) {
        this.url = url
    }

    constructor(url: String, name: String?) {
        this.url = url
        this.name = name
    }

    constructor(url: String, name: String?, subscribedEvents: List<String>?) {
        this.url = url
        this.name = name
        this.subscribedEvents = subscribedEvents ?: emptyList()
    }

    fun toEntity(): EndpointEntity {
        val entity = EndpointEntity()
        entity.url = this.url
        entity.name = this.name
        entity.subscribedEvents = this.subscribedEvents
        entity.active = true
        return entity
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is EndpointDto) return false
        return url == other.url && name == other.name && subscribedEvents == other.subscribedEvents
    }

    override fun hashCode(): Int {
        return Objects.hash(url, name, subscribedEvents)
    }

    override fun toString(): String {
        return "EndpointDto(url='$url', name=$name, subscribedEvents=$subscribedEvents)"
    }

    companion object {
        @JvmStatic
        fun fromEntity(entity: EndpointEntity): EndpointDto {
            return EndpointDto(
                url = entity.url,
                name = entity.name,
                subscribedEvents = entity.subscribedEvents ?: emptyList()
            )
        }
    }
}

typealias EndpontDto = EndpointDto
