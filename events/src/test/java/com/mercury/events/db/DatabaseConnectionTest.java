package com.mercury.events.db;

import com.mercury.events.db.entity.EventEntity;
import com.mercury.events.db.entity.OutboxEventEntity;
import com.mercury.events.db.repository.EventRepository;
import com.mercury.events.db.repository.OutboxEventRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

@SpringBootTest
@ActiveProfiles("test")
class DatabaseConnectionTest {

    @Autowired(required = false)
    private DataSource dataSource;

    @Autowired(required = false)
    private EventRepository eventRepository;

    @Autowired(required = false)
    private OutboxEventRepository outboxEventRepository;

    private boolean isDatabaseReachable = false;

    @BeforeEach
    void checkDatabaseConnectivity() {
        if (dataSource != null) {
            try (Connection conn = dataSource.getConnection()) {
                isDatabaseReachable = conn.isValid(2);
            } catch (Exception e) {
                isDatabaseReachable = false;
            }
        }
    }

    @Test
    @DisplayName("Database Connection: should establish a valid JDBC connection when Postgres is running")
    void shouldEstablishValidDatabaseConnection() throws SQLException {
        assumeTrue(isDatabaseReachable, "PostgreSQL is not reachable. Skipping test.");
        try (Connection connection = dataSource.getConnection()) {
            assertThat(connection).isNotNull();
            assertThat(connection.isValid(2)).isTrue();
            assertThat(connection.getMetaData().getDatabaseProductName()).isNotEmpty();
        }
    }

    @Test
    @DisplayName("Event Repository: should insert, query and verify EventEntity persistence")
    void shouldPersistAndRetrieveEventEntity() {
        assumeTrue(isDatabaseReachable, "PostgreSQL is not reachable. Skipping test.");
        String payload = "{\"customerId\":\"c-100\",\"total\":49.90}";
        EventEntity event = new EventEntity("CUSTOMER_ORDERED", payload);

        EventEntity saved = eventRepository.save(event);

        assertThat(saved.getId()).isNotNull();
        assertThat(saved.getCreatedAt()).isNotNull();
        assertThat(saved.getEventType()).isEqualTo("CUSTOMER_ORDERED");
        assertThat(saved.getPayload()).isEqualTo(payload);

        Optional<EventEntity> retrieved = eventRepository.findById(saved.getId());
        assertThat(retrieved).isPresent();
        assertThat(retrieved.get().getEventType()).isEqualTo("CUSTOMER_ORDERED");
    }

    @Test
    @DisplayName("Outbox Event Repository: should insert and query OutboxEventEntity matching the updated migration schema")
    void shouldPersistAndRetrieveOutboxEventEntity() {
        assumeTrue(isDatabaseReachable, "PostgreSQL is not reachable. Skipping test.");
        String payload = "{\"notificationId\":\"n-555\",\"channel\":\"EMAIL\"}";
        OutboxEventEntity outboxEvent = new OutboxEventEntity("NOTIFICATION_SENT", payload);

        OutboxEventEntity saved = outboxEventRepository.save(outboxEvent);

        assertThat(saved.getId()).isNotNull();
        assertThat(saved.getCreatedAt()).isNotNull();
        assertThat(saved.getType()).isEqualTo("NOTIFICATION_SENT");
        assertThat(saved.getPayload()).isEqualTo(payload);

        List<OutboxEventEntity> foundByType = outboxEventRepository.findByType("NOTIFICATION_SENT");
        assertThat(foundByType).isNotEmpty();
        assertThat(foundByType)
                .extracting(OutboxEventEntity::getId)
                .contains(saved.getId());
    }
}
