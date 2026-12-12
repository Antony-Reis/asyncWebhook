package com.mercury.endpoint.database.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;

@Entity
@Table(name = "endpoints")
public class EndpointEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Long id;

    @Column(name = "url", length = 300, nullable = false)
    private String url;

    @Column(name = "name", length = 100)
    private String name;

    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(name = "subscribed_events", columnDefinition = "varchar(100)[]")
    private List<String> subscribedEvents;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "active")
    private Boolean active = true;

    public EndpointEntity() {
    }

    public EndpointEntity(Long id, String url, String name, List<String> subscribedEvents, LocalDateTime createdAt, Boolean active) {
        this.id = id;
        this.url = url;
        this.name = name != null ? name.toLowerCase(java.util.Locale.ROOT) : null;
        this.subscribedEvents = subscribedEvents != null ? subscribedEvents.stream().map(s -> s == null ? null : s.toLowerCase(java.util.Locale.ROOT)).collect(java.util.stream.Collectors.toList()) : null;
        this.createdAt = createdAt;
        this.active = active != null ? active : true;
    }

    public EndpointEntity(String url, String name, List<String> subscribedEvents) {
        this.url = url;
        this.name = name != null ? name.toLowerCase(java.util.Locale.ROOT) : null;
        this.subscribedEvents = subscribedEvents != null ? subscribedEvents.stream().map(s -> s == null ? null : s.toLowerCase(java.util.Locale.ROOT)).collect(java.util.stream.Collectors.toList()) : null;
        this.active = true;
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getUrl() {
        return url;
    }

    public void setUrl(String url) {
        this.url = url;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name != null ? name.toLowerCase(java.util.Locale.ROOT) : null;
    }

    public List<String> getSubscribedEvents() {
        return subscribedEvents;
    }

    public void setSubscribedEvents(List<String> subscribedEvents) {
        this.subscribedEvents = subscribedEvents != null ? subscribedEvents.stream().map(s -> s == null ? null : s.toLowerCase(java.util.Locale.ROOT)).collect(java.util.stream.Collectors.toList()) : null;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }

    public Boolean getActive() {
        return active;
    }

    public void setActive(Boolean active) {
        this.active = active;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        EndpointEntity that = (EndpointEntity) o;
        return Objects.equals(id, that.id);
    }

    @Override
    public int hashCode() {
        return Objects.hashCode(id);
    }

    @Override
    public String toString() {
        return "EndpointEntity{" +
                "id=" + id +
                ", url='" + url + '\'' +
                ", name='" + name + '\'' +
                ", subscribedEvents=" + subscribedEvents +
                ", createdAt=" + createdAt +
                ", active=" + active +
                '}';
    }
}
