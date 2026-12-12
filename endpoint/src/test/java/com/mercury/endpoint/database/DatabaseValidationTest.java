package com.mercury.endpoint.database;

import com.mercury.endpoint.database.model.EndpointEntity;
import com.mercury.endpoint.database.repository.EndpointRepository;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.CreationTimestamp;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.io.InputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.ResultSet;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("Database and Entity Mapping Validation Tests")
class DatabaseValidationTest {

    private boolean isPostgresReachable() {
        try (Socket socket = new Socket()) {
            String host = System.getenv().getOrDefault("DB_HOST", "localhost");
            int port = Integer.parseInt(System.getenv().getOrDefault("DB_PORT", "5432"));
            socket.connect(new InetSocketAddress(host, port), 1500);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    // ==========================================
    // JPA ENTITY MAPPING VALIDATION
    // ==========================================
    @Nested
    @DisplayName("JPA Mapping Validation for EndpointEntity")
    class EntityMappingValidationTests {

        @Test
        @DisplayName("Should have @Entity and @Table(name = 'endpoints') annotations")
        void testEntityAndTableAnnotations() {
            assertTrue(EndpointEntity.class.isAnnotationPresent(Entity.class),
                    "Class EndpointEntity must be annotated with @Entity");

            Table table = EndpointEntity.class.getAnnotation(Table.class);
            assertNotNull(table, "Class EndpointEntity must have @Table annotation");
            assertEquals("endpoints", table.name(), "Table name must be 'endpoints'");
        }

        @Test
        @DisplayName("Field 'id' should be Primary Key with GenerationType.IDENTITY")
        void testIdFieldMapping() throws NoSuchFieldException {
            Field idField = EndpointEntity.class.getDeclaredField("id");

            assertTrue(idField.isAnnotationPresent(Id.class), "Field 'id' must have @Id");

            GeneratedValue genVal = idField.getAnnotation(GeneratedValue.class);
            assertNotNull(genVal, "Field 'id' must have @GeneratedValue");
            assertEquals(GenerationType.IDENTITY, genVal.strategy(), "Strategy must be GenerationType.IDENTITY");

            Column column = idField.getAnnotation(Column.class);
            assertNotNull(column);
            assertEquals("id", column.name());
        }

        @Test
        @DisplayName("Field 'url' should be mapped as NOT NULL and max length 300")
        void testUrlFieldMapping() throws NoSuchFieldException {
            Field urlField = EndpointEntity.class.getDeclaredField("url");
            Column column = urlField.getAnnotation(Column.class);

            assertNotNull(column, "Field 'url' must have @Column");
            assertEquals("url", column.name());
            assertFalse(column.nullable(), "Field 'url' cannot be null (nullable = false)");
            assertEquals(300, column.length(), "Max length of 'url' field must be 300");
        }

        @Test
        @DisplayName("Field 'name' should have max length 100")
        void testNameFieldMapping() throws NoSuchFieldException {
            Field nameField = EndpointEntity.class.getDeclaredField("name");
            Column column = nameField.getAnnotation(Column.class);

            assertNotNull(column, "Field 'name' must have @Column");
            assertEquals("name", column.name());
            assertEquals(100, column.length(), "Max length of 'name' must be 100");
        }

        @Test
        @DisplayName("Field 'subscribedEvents' should be mapped to 'subscribed_events' with varchar(100)[] array")
        void testSubscribedEventsFieldMapping() throws NoSuchFieldException {
            Field field = EndpointEntity.class.getDeclaredField("subscribedEvents");
            Column column = field.getAnnotation(Column.class);

            assertNotNull(column, "Field 'subscribedEvents' must have @Column");
            assertEquals("subscribed_events", column.name());
            assertEquals("varchar(100)[]", column.columnDefinition());
        }

        @Test
        @DisplayName("Field 'createdAt' should have @CreationTimestamp and updatable=false")
        void testCreatedAtFieldMapping() throws NoSuchFieldException {
            Field field = EndpointEntity.class.getDeclaredField("createdAt");

            assertTrue(field.isAnnotationPresent(CreationTimestamp.class),
                    "Field 'createdAt' must have @CreationTimestamp");

            Column column = field.getAnnotation(Column.class);
            assertNotNull(column);
            assertEquals("created_at", column.name());
            assertFalse(column.nullable(), "'created_at' must be nullable = false");
            assertFalse(column.updatable(), "'created_at' must not be updatable (updatable = false)");
        }

        @Test
        @DisplayName("Field 'active' should be mapped to column 'active'")
        void testActiveFieldMapping() throws NoSuchFieldException {
            Field field = EndpointEntity.class.getDeclaredField("active");
            Column column = field.getAnnotation(Column.class);

            assertNotNull(column);
            assertEquals("active", column.name());
        }

        @Test
        @DisplayName("Should validate entity behavior (equals, hashCode, and constructors)")
        void testEntityBehavior() {
            LocalDateTime now = LocalDateTime.now();
            EndpointEntity e1 = new EndpointEntity(1L, "https://api.com", "App", List.of("EVT1"), now, true);
            EndpointEntity e2 = new EndpointEntity(1L, "https://api.com", "App", List.of("EVT1"), now, true);
            EndpointEntity e3 = new EndpointEntity(2L, "https://api.com", "App", List.of("EVT1"), now, true);

            assertEquals(e1, e2, "Entities with the same ID must be equal");
            assertNotEquals(e1, e3, "Entities with distinct IDs must not be equal");
            assertEquals(e1.hashCode(), e2.hashCode());
            assertTrue(e1.toString().contains("endpoints") || e1.toString().contains("EndpointEntity"));
        }
    }

    // ==========================================
    // REPOSITORY CONTRACT VALIDATION
    // ==========================================
    @Nested
    @DisplayName("EndpointRepository Contract Validation")
    class RepositoryContractTests {

        @Test
        @DisplayName("EndpointRepository should extend JpaRepository")
        void testRepositoryInheritance() {
            assertTrue(JpaRepository.class.isAssignableFrom(EndpointRepository.class),
                    "EndpointRepository must inherit from JpaRepository");
        }

        @Test
        @DisplayName("EndpointRepository should declare methods for active status and URL existence")
        void testRepositoryMethodDeclarations() throws NoSuchMethodException {
            Method findByActiveTrue = EndpointRepository.class.getMethod("findByActiveTrue", Pageable.class);
            assertNotNull(findByActiveTrue);

            Method findByActiveFalse = EndpointRepository.class.getMethod("findByActiveFalse", Pageable.class);
            assertNotNull(findByActiveFalse);

            Method findByActive = EndpointRepository.class.getMethod("findByActive", Boolean.class, Pageable.class);
            assertNotNull(findByActive);

            Method existsByUrl = EndpointRepository.class.getMethod("existsByUrl", String.class);
            assertNotNull(existsByUrl);
            assertEquals(boolean.class, existsByUrl.getReturnType());

            Method existsByUrlAndIdNot = EndpointRepository.class.getMethod("existsByUrlAndIdNot", String.class, Long.class);
            assertNotNull(existsByUrlAndIdNot);
            assertEquals(boolean.class, existsByUrlAndIdNot.getReturnType());

            Method findUrlsBySubscribedEvent = EndpointRepository.class.getMethod("findUrlsBySubscribedEvent", String.class);
            assertNotNull(findUrlsBySubscribedEvent);
            assertEquals(List.class, findUrlsBySubscribedEvent.getReturnType());
        }
    }

    // ==========================================
    // FLYWAY MIGRATION SCRIPT VALIDATION
    // ==========================================
    @Nested
    @DisplayName("Flyway Migration Script Validation (V1)")
    class FlywayMigrationValidationTests {

        @Test
        @DisplayName("Script V1__create_endpoint_table.sql should exist and contain valid DDL structure")
        void testFlywayV1ScriptStructure() throws Exception {
            String scriptPath = "db/migration/V1__create_endpoint_table.sql";
            try (InputStream is = getClass().getClassLoader().getResourceAsStream(scriptPath)) {
                assertNotNull(is, "Migration file V1__create_endpoint_table.sql must exist in resources/db/migration");

                String sql = new String(is.readAllBytes(), StandardCharsets.UTF_8).toUpperCase();

                assertTrue(sql.contains("CREATE TABLE ENDPOINTS"), "DDL must contain 'CREATE TABLE endpoints'");
                assertTrue(sql.contains("ID") && sql.contains("PRIMARY KEY"), "DDL must contain ID PRIMARY KEY column");
                assertTrue(sql.contains("URL") && sql.contains("VARCHAR(300)") && sql.contains("NOT NULL"),
                        "DDL must contain URL VARCHAR(300) NOT NULL column");
                assertTrue(sql.contains("NAME") && sql.contains("VARCHAR(100)"), "DDL must contain NAME VARCHAR(100)");
                assertTrue(sql.contains("SUBSCRIBED_EVENTS") && sql.contains("VARCHAR(100)[]"),
                        "DDL must contain SUBSCRIBED_EVENTS VARCHAR(100)[]");
                assertTrue(sql.contains("CREATED_AT") && sql.contains("TIMESTAMP") && sql.contains("NOT NULL"),
                        "DDL must contain CREATED_AT TIMESTAMP NOT NULL");
                assertTrue(sql.contains("ACTIVE") && sql.contains("BOOLEAN") && sql.contains("DEFAULT TRUE"),
                        "DDL must contain ACTIVE BOOLEAN DEFAULT TRUE");
            }
        }
    }

    // ==========================================
    // DYNAMIC TABLE VALIDATION ON LIVE DATABASE
    // ==========================================
    @Nested
    @DisplayName("Dynamic Table Validation on Live PostgreSQL")
    class LiveDatabaseSchemaValidationTests {

        @Test
        @DisplayName("Should validate in PostgreSQL that table 'endpoints' and its columns exist")
        void testLiveTableAndColumnsExist() throws Exception {
            Assumptions.assumeTrue(isPostgresReachable(),
                    "PostgreSQL offline. Run 'docker-compose up -d' for physical schema validation.");

            String host = System.getenv().getOrDefault("DB_HOST", "localhost");
            int port = Integer.parseInt(System.getenv().getOrDefault("DB_PORT", "5432"));
            String db = System.getenv().getOrDefault("DB_NAME", "endpoint_db");
            String user = System.getenv().getOrDefault("DB_USER", "postgres");
            String pass = System.getenv().getOrDefault("DB_PASSWORD", "postgres");

            HikariConfig config = new HikariConfig();
            config.setJdbcUrl("jdbc:postgresql://" + host + ":" + port + "/" + db);
            config.setUsername(user);
            config.setPassword(pass);
            config.setConnectionTimeout(5000);

            try (HikariDataSource ds = new HikariDataSource(config);
                 Connection connection = ds.getConnection()) {

                DatabaseMetaData metaData = connection.getMetaData();

                // Check existence of endpoints table
                try (ResultSet rsTables = metaData.getTables(null, "public", "endpoints", new String[]{"TABLE"})) {
                    assertTrue(rsTables.next(), "Table 'endpoints' must exist in schema 'public'");
                }

                // Check essential columns
                try (ResultSet rsCols = metaData.getColumns(null, "public", "endpoints", null)) {
                    boolean hasId = false;
                    boolean hasUrl = false;
                    boolean hasName = false;
                    boolean hasCreatedAt = false;
                    boolean hasActive = false;

                    while (rsCols.next()) {
                        String colName = rsCols.getString("COLUMN_NAME");
                        if ("id".equalsIgnoreCase(colName)) hasId = true;
                        if ("url".equalsIgnoreCase(colName)) hasUrl = true;
                        if ("name".equalsIgnoreCase(colName)) hasName = true;
                        if ("created_at".equalsIgnoreCase(colName)) hasCreatedAt = true;
                        if ("active".equalsIgnoreCase(colName)) hasActive = true;
                    }

                    assertTrue(hasId, "Column 'id' must exist in table 'endpoints'");
                    assertTrue(hasUrl, "Column 'url' must exist in table 'endpoints'");
                    assertTrue(hasName, "Column 'name' must exist in table 'endpoints'");
                    assertTrue(hasCreatedAt, "Column 'created_at' must exist in table 'endpoints'");
                    assertTrue(hasActive, "Column 'active' must exist in table 'endpoints'");
                }
            }
        }
    }
}
