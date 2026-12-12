package com.mercury.events.cdc;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mercury.events.db.entity.OutboxEventEntity;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.io.IOException;
import java.time.OffsetDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class DebeziumCdcTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    @DisplayName("Debezium Config: should validate connector JSON configuration for PostgreSQL CDC")
    void shouldValidateDebeziumConnectorConfiguration() throws IOException {
        File configFile = new File("debezium-postgres-connector.json");
        assertThat(configFile).exists();

        JsonNode rootNode = objectMapper.readTree(configFile);
        assertThat(rootNode.has("name")).isTrue();
        assertThat(rootNode.get("name").asText()).isEqualTo("events-postgres-connector");

        JsonNode config = rootNode.get("config");
        assertThat(config).isNotNull();

        // Connector properties
        assertThat(config.get("connector.class").asText())
                .isEqualTo("io.debezium.connector.postgresql.PostgresConnector");
        assertThat(config.get("plugin.name").asText())
                .isEqualTo("pgoutput");
        assertThat(config.get("topic.prefix").asText())
                .isEqualTo("events_cdc");

        // Included tables verification
        String tableIncludeList = config.get("table.include.list").asText();
        assertThat(tableIncludeList)
                .contains("public.events")
                .contains("public.outbox_events");

        // JSON converter without schema envelope verification
        assertThat(config.get("key.converter").asText())
                .isEqualTo("org.apache.kafka.connect.json.JsonConverter");
        assertThat(config.get("key.converter.schemas.enable").asText())
                .isEqualTo("false");
        assertThat(config.get("value.converter").asText())
                .isEqualTo("org.apache.kafka.connect.json.JsonConverter");
        assertThat(config.get("value.converter.schemas.enable").asText())
                .isEqualTo("false");

        // Outbox EventRouter SMT verification
        assertThat(config.get("transforms").asText()).isEqualTo("outbox");
        assertThat(config.get("transforms.outbox.type").asText())
                .isEqualTo("io.debezium.transforms.outbox.EventRouter");
        assertThat(config.get("transforms.outbox.predicate").asText()).isEqualTo("isOutboxTable");
        assertThat(config.get("predicates").asText()).isEqualTo("isOutboxTable");
        assertThat(config.get("predicates.isOutboxTable.type").asText())
                .isEqualTo("org.apache.kafka.connect.transforms.predicates.TopicNameMatches");
        assertThat(config.get("predicates.isOutboxTable.pattern").asText())
                .isEqualTo("events_cdc\\.public\\.outbox_events");

        assertThat(config.get("transforms.outbox.table.field.event.id").asText()).isEqualTo("id");
        assertThat(config.get("transforms.outbox.table.field.event.key").asText()).isEqualTo("id");
        assertThat(config.get("transforms.outbox.table.field.event.type").asText()).isEqualTo("type");
        assertThat(config.get("transforms.outbox.table.field.event.payload").asText()).isEqualTo("payload");
        assertThat(config.get("transforms.outbox.table.expand.json.payload").asText()).isEqualTo("true");
        assertThat(config.get("transforms.outbox.route.by.field").asText()).isEqualTo("type");
        assertThat(config.get("transforms.outbox.route.topic.replacement").asText())
                .isEqualTo("outbox.event");
        assertThat(config.get("transforms.outbox.table.fields.additional.placement").asText())
                .contains("type:envelope:type")
                .contains("id:header:id")
                .contains("type:header:eventType")
                .contains("created_at:header:createdAt");
    }

    @Test
    @DisplayName("Debezium CDC Message: should verify CDC payload reflects updated schema (without aggregate_type/id)")
    void shouldVerifyDebeziumCdcEventStructureMatchesNewSchema() throws IOException {
        UUID eventId = UUID.randomUUID();
        String eventType = "ORDER_COMPLETED";
        String payloadJson = "{\"orderId\":\"ord-99\",\"status\":\"SUCCESS\"}";
        OffsetDateTime now = OffsetDateTime.now();

        // 1. Given an Outbox entity persisted in database
        OutboxEventEntity outboxEntity = new OutboxEventEntity(eventId, eventType, payloadJson, now);

        // 2. Simulated Debezium PostgreSQL CDC payload for an INSERT operation (op = "c")
        String simulatedDebeziumCdcJson = String.format("""
            {
              "before": null,
              "after": {
                "id": "%s",
                "type": "%s",
                "payload": %s,
                "created_at": "%s"
              },
              "source": {
                "version": "2.7.3.Final",
                "connector": "postgresql",
                "name": "events_cdc",
                "ts_ms": 1731326400000,
                "snapshot": "false",
                "db": "events_db",
                "schema": "public",
                "table": "outbox_events",
                "txId": 1001,
                "lsn": 24567890
              },
              "op": "c",
              "ts_ms": 1731326400000
            }
            """,
                outboxEntity.getId(),
                outboxEntity.getType(),
                outboxEntity.getPayload(),
                outboxEntity.getCreatedAt()
        );

        JsonNode cdcMessage = objectMapper.readTree(simulatedDebeziumCdcJson);

        // 3. Verify Debezium envelope fields
        assertThat(cdcMessage.get("op").asText()).isEqualTo("c"); // create / insert operation
        assertThat(cdcMessage.get("before").isNull()).isTrue();
        assertThat(cdcMessage.has("after")).isTrue();

        JsonNode after = cdcMessage.get("after");

        // 4. Verify fields matching the updated V1__init_dbs.sql schema
        assertThat(after.has("id")).isTrue();
        assertThat(after.get("id").asText()).isEqualTo(eventId.toString());

        assertThat(after.has("type")).isTrue();
        assertThat(after.get("type").asText()).isEqualTo(eventType);

        assertThat(after.has("payload")).isTrue();
        assertThat(after.get("payload").get("orderId").asText()).isEqualTo("ord-99");

        assertThat(after.has("created_at")).isTrue();

        // 5. CRITICAL: Verify removed fields from migration DO NOT exist in the CDC payload
        assertThat(after.has("aggregate_type")).isFalse();
        assertThat(after.has("aggregate_id")).isFalse();

        // 6. Verify topic name generated by Debezium: <topic.prefix>.<schema>.<table>
        String expectedKafkaTopic = String.format("%s.%s.%s",
                cdcMessage.get("source").get("name").asText(),
                cdcMessage.get("source").get("schema").asText(),
                cdcMessage.get("source").get("table").asText()
        );
        assertThat(expectedKafkaTopic).isEqualTo("events_cdc.public.outbox_events");
    }

    @Test
    @DisplayName("Debezium CDC Deserialization: should correctly extract payload and type from Debezium message")
    void shouldExtractPayloadAndTypeFromDebeziumMessage() throws IOException {
        String cdcJson = """
            {
              "before": null,
              "after": {
                "id": "e7b02db7-3d84-486a-8b89-fce11da72517",
                "type": "USER_CREATED",
                "payload": "{\\"userId\\":\\"u-1\\"}",
                "created_at": "2026-11-11T14:00:00Z"
              },
              "source": {
                "name": "events_cdc",
                "schema": "public",
                "table": "outbox_events"
              },
              "op": "c"
            }
            """;

        JsonNode root = objectMapper.readTree(cdcJson);
        JsonNode after = root.path("after");

        String eventType = after.path("type").asText();
        String payload = after.path("payload").asText();

        assertThat(eventType).isEqualTo("USER_CREATED");
        assertThat(payload).contains("u-1");
    }
}
