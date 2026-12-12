package com.mercury.endpoint.database;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import javax.sql.DataSource;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("Database Connectivity Tests (PostgreSQL)")
class DatabaseConnectivityTest {

    private static final String DEFAULT_HOST = "localhost";
    private static final int DEFAULT_PORT = 5432;
    private static final String DEFAULT_DB = "endpoint_db";
    private static final String DEFAULT_USER = "postgres";
    private static final String DEFAULT_PASS = "postgres";

    private String getDbHost() {
        return System.getenv().getOrDefault("DB_HOST", DEFAULT_HOST);
    }

    private int getDbPort() {
        try {
            return Integer.parseInt(System.getenv().getOrDefault("DB_PORT", String.valueOf(DEFAULT_PORT)));
        } catch (NumberFormatException e) {
            return DEFAULT_PORT;
        }
    }

    private String getDbName() {
        return System.getenv().getOrDefault("DB_NAME", DEFAULT_DB);
    }

    private String getDbUser() {
        return System.getenv().getOrDefault("DB_USER", DEFAULT_USER);
    }

    private String getDbPassword() {
        return System.getenv().getOrDefault("DB_PASSWORD", DEFAULT_PASS);
    }

    private boolean isPostgresReachable() {
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(getDbHost(), getDbPort()), 1500);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    @Nested
    @DisplayName("Connection Pool Configuration Validation (HikariCP)")
    class ConnectionPoolConfigurationTests {

        @Test
        @DisplayName("Should correctly configure HikariDataSource parameters")
        void testHikariConfiguration() {
            HikariConfig config = new HikariConfig();
            config.setJdbcUrl("jdbc:postgresql://" + getDbHost() + ":" + getDbPort() + "/" + getDbName());
            config.setUsername(getDbUser());
            config.setPassword(getDbPassword());
            config.setDriverClassName("org.postgresql.Driver");
            config.setMaximumPoolSize(10);
            config.setMinimumIdle(2);
            config.setConnectionTimeout(30000);
            config.setIdleTimeout(30000);
            config.setMaxLifetime(1800000);
            config.setPoolName("HikariCP-Postgres-Test");

            assertEquals(10, config.getMaximumPoolSize());
            assertEquals(2, config.getMinimumIdle());
            assertEquals(30000, config.getConnectionTimeout());
            assertEquals(30000, config.getIdleTimeout());
            assertEquals(1800000, config.getMaxLifetime());
            assertEquals("org.postgresql.Driver", config.getDriverClassName());
            assertTrue(config.getJdbcUrl().contains("postgresql"));
            assertEquals("HikariCP-Postgres-Test", config.getPoolName());
        }

        @Test
        @DisplayName("Should validate JDBC URL format for PostgreSQL")
        void testJdbcUrlFormat() {
            String url = "jdbc:postgresql://" + getDbHost() + ":" + getDbPort() + "/" + getDbName();
            assertTrue(url.startsWith("jdbc:postgresql://"), "URL must start with jdbc:postgresql://");
            assertTrue(url.contains(":" + getDbPort()), "URL must contain PostgreSQL port");
            assertTrue(url.endsWith("/" + getDbName()), "URL must contain database name");
        }

        @Test
        @DisplayName("Should successfully load PostgreSQL JDBC driver")
        void testDriverLoading() {
            assertDoesNotThrow(() -> {
                Class<?> driverClass = Class.forName("org.postgresql.Driver");
                assertNotNull(driverClass);
            }, "The org.postgresql.Driver must be present on the classpath");
        }
    }

    @Nested
    @DisplayName("Live Connectivity Tests with PostgreSQL")
    class LiveConnectivityTests {

        @Test
        @DisplayName("Should connect to database and execute validation query (SELECT 1)")
        void testLiveDatabaseConnectionAndPing() throws SQLException {
            boolean reachable = isPostgresReachable();
            Assumptions.assumeTrue(reachable,
                    "PostgreSQL offline at " + getDbHost() + ":" + getDbPort() +
                            ". Run 'docker-compose up -d' to start the database.");

            HikariConfig config = new HikariConfig();
            config.setJdbcUrl("jdbc:postgresql://" + getDbHost() + ":" + getDbPort() + "/" + getDbName());
            config.setUsername(getDbUser());
            config.setPassword(getDbPassword());
            config.setDriverClassName("org.postgresql.Driver");
            config.setConnectionTimeout(5000);

            try (HikariDataSource ds = new HikariDataSource(config);
                 Connection connection = ds.getConnection()) {

                assertNotNull(connection, "Connection must not be null");
                assertTrue(connection.isValid(2), "Connection must be valid");
                assertFalse(connection.isClosed(), "Connection must be open");

                try (Statement stmt = connection.createStatement();
                     ResultSet rs = stmt.executeQuery("SELECT 1")) {
                    assertTrue(rs.next(), "Query SELECT 1 must return at least one row");
                    assertEquals(1, rs.getInt(1), "The result of SELECT 1 must be 1");
                }
            }
        }

        @Test
        @DisplayName("Should verify live connection metadata (PostgreSQL and version)")
        void testLiveDatabaseMetadata() throws SQLException {
            boolean reachable = isPostgresReachable();
            Assumptions.assumeTrue(reachable,
                    "PostgreSQL offline at " + getDbHost() + ":" + getDbPort() +
                            ". Run 'docker-compose up -d' to start the database.");

            HikariConfig config = new HikariConfig();
            config.setJdbcUrl("jdbc:postgresql://" + getDbHost() + ":" + getDbPort() + "/" + getDbName());
            config.setUsername(getDbUser());
            config.setPassword(getDbPassword());
            config.setConnectionTimeout(5000);

            try (HikariDataSource ds = new HikariDataSource(config);
                 Connection connection = ds.getConnection()) {

                String productName = connection.getMetaData().getDatabaseProductName();
                String productVersion = connection.getMetaData().getDatabaseProductVersion();

                assertNotNull(productName);
                assertTrue(productName.equalsIgnoreCase("PostgreSQL"), "The connected DBMS must be PostgreSQL");
                assertNotNull(productVersion);
            }
        }

        @Test
        @DisplayName("Should fail with SQLException when credentials are invalid")
        void testConnectionFailureWithInvalidCredentials() {
            boolean reachable = isPostgresReachable();
            Assumptions.assumeTrue(reachable,
                    "PostgreSQL offline at " + getDbHost() + ":" + getDbPort() +
                            ". Run 'docker-compose up -d' to start the database.");

            HikariConfig config = new HikariConfig();
            config.setJdbcUrl("jdbc:postgresql://" + getDbHost() + ":" + getDbPort() + "/" + getDbName());
            config.setUsername("invalid_user_12345");
            config.setPassword("wrong_password_xyz");
            config.setConnectionTimeout(3000);

            assertThrows(Exception.class, () -> {
                try (HikariDataSource ds = new HikariDataSource(config)) {
                    ds.getConnection();
                }
            }, "Should throw exception when attempting to connect with invalid credentials");
        }
    }
}
