package com.artillexstudios.axplayerwarps.database.migration;

import com.artillexstudios.axplayerwarps.database.impl.Base;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class H2ToMySqlMigratorTest {
    private String sourceUrl;
    private String destinationUrl;

    @BeforeEach
    void setUp() {
        sourceUrl = memoryUrl("source");
        destinationUrl = memoryUrl("destination");
        new TestDatabase(sourceUrl).setup();
        new TestDatabase(destinationUrl).setup();
    }

    @Test
    void copiesAllTablesAndPreservesIdsAndValues() throws Exception {
        try (Connection source = connection(sourceUrl); Connection destination = connection(destinationUrl)) {
            seedCompleteDatabase(source);

            H2ToMySqlMigrator.MigrationResult result = H2ToMySqlMigrator.migrate(source, destination);

            assertEquals(12, result.totalRows());
            assertEquals(1, result.rowsByTable().get("axplayerwarps_warps"));
            assertEquals(42, queryLong(destination, "SELECT id FROM axplayerwarps_warps"));
            assertEquals("ตลาดกลาง", queryString(destination, "SELECT name FROM axplayerwarps_warps WHERE id = 42"));
            assertEquals("PVP เปิดใช้งาน", queryString(destination, "SELECT warning_reason FROM axplayerwarps_warps WHERE id = 42"));
            assertEquals(1, queryLong(destination, "SELECT warning_zone FROM axplayerwarps_warps WHERE id = 42"));
            assertEquals(73, queryLong(destination, "SELECT id FROM axplayerwarps_blacklisted"));
            assertTrue(destination.getAutoCommit());
        }
    }

    @Test
    void suppliesDefaultsForLegacyWarningColumns() throws Exception {
        try (Connection source = connection(sourceUrl); Connection destination = connection(destinationUrl)) {
            execute(source, "ALTER TABLE axplayerwarps_warps DROP COLUMN warning_zone");
            execute(source, "ALTER TABLE axplayerwarps_warps DROP COLUMN warning_reason");
            seedLookupRows(source);
            execute(source, """
                    INSERT INTO axplayerwarps_warps
                    (id, owner_id, world_id, x, y, z, yaw, pitch, name, description, category_id, icon_id,
                     created, currency_id, price, earned_money, access)
                    VALUES (42, 7, 5, 1, 2, 3, 4, 5, 'legacy', NULL, 3, 2, 1000, 9, 0, 0, 0)
                    """);

            H2ToMySqlMigrator.migrate(source, destination);

            assertEquals(0, queryLong(destination, "SELECT warning_zone FROM axplayerwarps_warps WHERE id = 42"));
            assertNull(queryString(destination, "SELECT warning_reason FROM axplayerwarps_warps WHERE id = 42"));
        }
    }

    @Test
    void refusesPopulatedDestinationWithoutChangingIt() throws Exception {
        try (Connection source = connection(sourceUrl); Connection destination = connection(destinationUrl)) {
            execute(destination, "INSERT INTO axplayerwarps_players (id, uuid, name) VALUES (1, 'target', 'Existing')");

            H2ToMySqlMigrator.MigrationException exception = assertThrows(
                    H2ToMySqlMigrator.MigrationException.class,
                    () -> H2ToMySqlMigrator.migrate(source, destination)
            );

            assertTrue(exception.getMessage().contains("not empty"));
            assertEquals(1, queryLong(destination, "SELECT COUNT(*) FROM axplayerwarps_players"));
        }
    }

    @Test
    void rejectsOrphanReferencesAndLeavesDestinationEmpty() throws Exception {
        try (Connection source = connection(sourceUrl); Connection destination = connection(destinationUrl)) {
            execute(source, "INSERT INTO axplayerwarps_players (id, uuid, name) VALUES (7, 'source', 'Source')");
            execute(source, "INSERT INTO axplayerwarps_visits (id, visitor_id, warp_id, date) VALUES (1, 7, 999, 1000)");

            H2ToMySqlMigrator.MigrationException exception = assertThrows(
                    H2ToMySqlMigrator.MigrationException.class,
                    () -> H2ToMySqlMigrator.migrate(source, destination)
            );

            assertTrue(exception.getMessage().contains("orphan"));
            assertEquals(0, queryLong(destination, "SELECT COUNT(*) FROM axplayerwarps_players"));
            assertEquals(0, queryLong(destination, "SELECT COUNT(*) FROM axplayerwarps_visits"));
        }
    }

    @Test
    void rollsBackRowsCopiedBeforeAMidMigrationFailure() throws Exception {
        try (Connection source = connection(sourceUrl); Connection destination = connection(destinationUrl)) {
            seedCompleteDatabase(source);
            execute(destination, "ALTER TABLE axplayerwarps_warps ALTER COLUMN name VARCHAR(3)");

            assertThrows(
                    H2ToMySqlMigrator.MigrationException.class,
                    () -> H2ToMySqlMigrator.migrate(source, destination)
            );

            assertEquals(0, queryLong(destination, "SELECT COUNT(*) FROM axplayerwarps_players"));
            assertEquals(0, queryLong(destination, "SELECT COUNT(*) FROM axplayerwarps_worlds"));
            assertEquals(0, queryLong(destination, "SELECT COUNT(*) FROM axplayerwarps_warps"));
        }
    }

    private static void seedCompleteDatabase(Connection source) throws SQLException {
        seedLookupRows(source);
        execute(source, "INSERT INTO axplayerwarps_players (id, uuid, name) VALUES (8, '00000000-0000-0000-0000-000000000008', 'Visitor')");
        execute(source, """
                INSERT INTO axplayerwarps_warps
                (id, owner_id, world_id, x, y, z, yaw, pitch, name, description, category_id, icon_id,
                 created, currency_id, price, earned_money, access, warning_zone, warning_reason)
                VALUES (42, 7, 5, 1.25, 64, -2.5, 90, 0, 'ตลาดกลาง', 'รายละเอียด', 3, 2,
                        123456789, 9, 25.5, 9.75, 0, 1, 'PVP เปิดใช้งาน')
                """);
        execute(source, "INSERT INTO axplayerwarps_visits (id, visitor_id, warp_id, date) VALUES (51, 8, 42, 1001)");
        execute(source, "INSERT INTO axplayerwarps_ratings (id, reviewer_id, warp_id, stars, date) VALUES (61, 8, 42, 5, 1002)");
        execute(source, "INSERT INTO axplayerwarps_favorites (id, player_id, warp_id, date) VALUES (71, 8, 42, 1003)");
        execute(source, "INSERT INTO axplayerwarps_whitelisted (id, player_id, warp_id, date) VALUES (72, 8, 42, 1004)");
        execute(source, "INSERT INTO axplayerwarps_blacklisted (id, player_id, warp_id, date) VALUES (73, 8, 42, 1005)");
    }

    private static void seedLookupRows(Connection source) throws SQLException {
        execute(source, "INSERT INTO axplayerwarps_players (id, uuid, name) VALUES (7, '00000000-0000-0000-0000-000000000007', 'Owner')");
        execute(source, "INSERT INTO axplayerwarps_currencies (id, currency) VALUES (9, 'Vault')");
        execute(source, "INSERT INTO axplayerwarps_worlds (id, world) VALUES (5, 'world')");
        execute(source, "INSERT INTO axplayerwarps_categories (id, category) VALUES (3, 'shop')");
        execute(source, "INSERT INTO axplayerwarps_materials (id, material) VALUES (2, 'PLAYER_HEAD')");
    }

    private static String memoryUrl(String role) {
        return "jdbc:h2:mem:" + role + "-" + UUID.randomUUID() + ";MODE=MySQL;DB_CLOSE_DELAY=-1";
    }

    private static Connection connection(String url) throws SQLException {
        return DriverManager.getConnection(url);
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

    private static final class TestDatabase extends Base {
        private final String url;

        private TestDatabase(String url) {
            this.url = url;
        }

        @Override
        public Connection getConnection() {
            try {
                return connection(url);
            } catch (SQLException exception) {
                throw new IllegalStateException(exception);
            }
        }
    }
}
