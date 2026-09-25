package com.artillexstudios.axplayerwarps.database.migration;

import com.artillexstudios.axplayerwarps.database.impl.Base;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class H2ToMySqlMigratorMySqlTest {
    private static final String[] TABLES = {
            "axplayerwarps_blacklisted", "axplayerwarps_whitelisted", "axplayerwarps_favorites",
            "axplayerwarps_ratings", "axplayerwarps_visits", "axplayerwarps_warps",
            "axplayerwarps_materials", "axplayerwarps_categories", "axplayerwarps_worlds",
            "axplayerwarps_currencies", "axplayerwarps_players"
    };

    private static String mysqlUrl;
    private static String mysqlUser;
    private static String mysqlPassword;

    @BeforeAll
    static void setUpMySql() throws Exception {
        mysqlUrl = System.getenv("AXPLAYERWARPS_TEST_MYSQL_URL");
        assumeTrue(mysqlUrl != null && !mysqlUrl.isBlank(), "MySQL integration URL is not configured");
        mysqlUser = System.getenv().getOrDefault("AXPLAYERWARPS_TEST_MYSQL_USER", "root");
        mysqlPassword = System.getenv().getOrDefault("AXPLAYERWARPS_TEST_MYSQL_PASSWORD", "");
        Class.forName("com.mysql.cj.jdbc.Driver");
        try (Connection connection = mysqlConnection()) {
            dropTables(connection);
        }
        new MySqlTestDatabase().setup();
    }

    @AfterAll
    static void cleanUpMySql() throws Exception {
        if (mysqlUrl == null || mysqlUrl.isBlank()) {
            return;
        }
        try (Connection connection = mysqlConnection()) {
            dropTables(connection);
        }
    }

    @Test
    void migratesIntoRealMySqlAndAdvancesAutoIncrement() throws Exception {
        String h2Url = "jdbc:h2:mem:mysql-source-" + UUID.randomUUID() + ";MODE=MySQL;DB_CLOSE_DELAY=-1";
        new H2TestDatabase(h2Url).setup();

        try (Connection source = DriverManager.getConnection(h2Url); Connection destination = mysqlConnection()) {
            execute(source, "INSERT INTO axplayerwarps_players (id, uuid, name) VALUES (7, '00000000-0000-0000-0000-000000000007', 'เจ้าของ')");
            execute(source, "INSERT INTO axplayerwarps_worlds (id, world) VALUES (5, 'world')");
            execute(source, """
                    INSERT INTO axplayerwarps_warps
                    (id, owner_id, world_id, x, y, z, yaw, pitch, name, description, created, price,
                     earned_money, access, warning_zone, warning_reason)
                    VALUES (42, 7, 5, 1.25, 64, -2.5, 90, 0, 'ตลาดกลาง', 'รายละเอียด', 123456789,
                            25.5, 9.75, 0, 1, 'PVP เปิดใช้งาน')
                    """);
            execute(source, "INSERT INTO axplayerwarps_visits (id, visitor_id, warp_id, date) VALUES (51, 7, 42, 1001)");

            H2ToMySqlMigrator.MigrationResult result = H2ToMySqlMigrator.migrate(source, destination);

            assertEquals(4, result.totalRows());
            assertEquals("ตลาดกลาง", queryString(destination, "SELECT name FROM axplayerwarps_warps WHERE id = 42"));
            assertEquals("PVP เปิดใช้งาน", queryString(destination, "SELECT warning_reason FROM axplayerwarps_warps WHERE id = 42"));
            assertEquals(51, queryLong(destination, "SELECT id FROM axplayerwarps_visits"));
            assertTrue(queryLong(destination, """
                    SELECT AUTO_INCREMENT FROM information_schema.TABLES
                    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'axplayerwarps_warps'
                    """) > 42);
        }
    }

    private static void dropTables(Connection connection) throws SQLException {
        for (String table : TABLES) {
            execute(connection, "DROP TABLE IF EXISTS " + table);
        }
    }

    private static Connection mysqlConnection() throws SQLException {
        return DriverManager.getConnection(mysqlUrl, mysqlUser, mysqlPassword);
    }

    private static void execute(Connection connection, String sql) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.executeUpdate(sql);
        }
    }

    private static long queryLong(Connection connection, String sql) throws SQLException {
        try (Statement statement = connection.createStatement(); ResultSet rows = statement.executeQuery(sql)) {
            rows.next();
            return rows.getLong(1);
        }
    }

    private static String queryString(Connection connection, String sql) throws SQLException {
        try (Statement statement = connection.createStatement(); ResultSet rows = statement.executeQuery(sql)) {
            rows.next();
            return rows.getString(1);
        }
    }

    private static final class MySqlTestDatabase extends Base {
        @Override
        public Connection getConnection() {
            try {
                return mysqlConnection();
            } catch (SQLException exception) {
                throw new IllegalStateException(exception);
            }
        }
    }

    private static final class H2TestDatabase extends Base {
        private final String url;

        private H2TestDatabase(String url) {
            this.url = url;
        }

        @Override
        public Connection getConnection() {
            try {
                return DriverManager.getConnection(url);
            } catch (SQLException exception) {
                throw new IllegalStateException(exception);
            }
        }
    }
}
