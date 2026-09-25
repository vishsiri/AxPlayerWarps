package com.artillexstudios.axplayerwarps.database.migration;

import com.artillexstudios.axplayerwarps.AxPlayerWarps;
import com.artillexstudios.axplayerwarps.database.Database;
import com.artillexstudios.axplayerwarps.database.impl.Base;
import org.h2.jdbc.JdbcConnection;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.StringJoiner;
import java.util.logging.Level;

import static com.artillexstudios.axplayerwarps.AxPlayerWarps.CONFIG;

public final class H2ToMySqlMigrator {
    private static final String CONFIG_PATH = "database.migration.h2-to-mysql.enabled";
    private static final DateTimeFormatter FILE_TIMESTAMP = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");
    private static final int BATCH_SIZE = 500;

    private static final List<TableSpec> TABLES = List.of(
            table("axplayerwarps_players", "id", "uuid", "name"),
            table("axplayerwarps_currencies", "id", "currency"),
            table("axplayerwarps_worlds", "id", "world"),
            table("axplayerwarps_categories", "id", "category"),
            table("axplayerwarps_materials", "id", "material"),
            table("axplayerwarps_warps", "id", "owner_id", "world_id", "x", "y", "z", "yaw", "pitch",
                    "name", "description", "category_id", "icon_id", "created", "currency_id", "price",
                    "earned_money", "access", "warning_zone", "warning_reason"),
            table("axplayerwarps_visits", "id", "visitor_id", "warp_id", "date"),
            table("axplayerwarps_ratings", "id", "reviewer_id", "warp_id", "stars", "date"),
            table("axplayerwarps_favorites", "id", "player_id", "warp_id", "date"),
            table("axplayerwarps_whitelisted", "id", "player_id", "warp_id", "date"),
            table("axplayerwarps_blacklisted", "id", "player_id", "warp_id", "date")
    );

    private static final List<ReferenceSpec> REFERENCES = List.of(
            reference("axplayerwarps_warps", "owner_id", "axplayerwarps_players", false),
            reference("axplayerwarps_warps", "world_id", "axplayerwarps_worlds", false),
            reference("axplayerwarps_warps", "category_id", "axplayerwarps_categories", true),
            reference("axplayerwarps_warps", "icon_id", "axplayerwarps_materials", true),
            reference("axplayerwarps_warps", "currency_id", "axplayerwarps_currencies", true),
            reference("axplayerwarps_visits", "visitor_id", "axplayerwarps_players", false),
            reference("axplayerwarps_visits", "warp_id", "axplayerwarps_warps", true),
            reference("axplayerwarps_ratings", "reviewer_id", "axplayerwarps_players", false),
            reference("axplayerwarps_ratings", "warp_id", "axplayerwarps_warps", false),
            reference("axplayerwarps_favorites", "player_id", "axplayerwarps_players", false),
            reference("axplayerwarps_favorites", "warp_id", "axplayerwarps_warps", false),
            reference("axplayerwarps_whitelisted", "player_id", "axplayerwarps_players", false),
            reference("axplayerwarps_whitelisted", "warp_id", "axplayerwarps_warps", false),
            reference("axplayerwarps_blacklisted", "player_id", "axplayerwarps_players", false),
            reference("axplayerwarps_blacklisted", "warp_id", "axplayerwarps_warps", false)
    );

    private H2ToMySqlMigrator() {
    }

    public static void runIfConfigured(AxPlayerWarps plugin, Database database) {
        if (!CONFIG.getBoolean(CONFIG_PATH, false)) {
            return;
        }

        if (!"mysql".equalsIgnoreCase(CONFIG.getString("database.type", "h2")) || !(database instanceof Base target)) {
            throw new MigrationException("H2 to MySQL migration requires database.type to be mysql.");
        }

        Path sourceFile = plugin.getDataFolder().toPath().resolve("data.mv.db").toAbsolutePath().normalize();
        if (!Files.isRegularFile(sourceFile)) {
            throw new MigrationException("H2 source file was not found: " + sourceFile);
        }

        String timestamp = FILE_TIMESTAMP.format(LocalDateTime.now());
        Path backupDirectory = plugin.getDataFolder().toPath().resolve("migration-backups");
        Path backupFile = backupDirectory.resolve("data-before-mysql-" + timestamp + ".mv.db");
        Path reportFile = backupDirectory.resolve("h2-to-mysql-" + timestamp + ".txt");

        try {
            Files.createDirectories(backupDirectory);
            Files.copy(sourceFile, backupFile, StandardCopyOption.COPY_ATTRIBUTES);
        } catch (IOException exception) {
            throw new MigrationException("Could not create the H2 backup before migration.", exception);
        }

        plugin.getLogger().info("Starting one-time H2 to MySQL migration. H2 backup: " + backupFile);
        MigrationResult result;
        try (Connection source = openH2(sourceFile); Connection destination = target.getConnection()) {
            if (destination == null) {
                throw new MigrationException("MySQL did not provide a database connection.");
            }
            result = migrate(source, destination);
        } catch (SQLException exception) {
            throw new MigrationException("Could not open the H2 or MySQL database for migration.", exception);
        }

        writeReport(reportFile, sourceFile, backupFile, result);
        CONFIG.set(CONFIG_PATH, false);
        CONFIG.save();

        plugin.getLogger().info("H2 to MySQL migration committed successfully. Migrated " + result.totalRows()
                + " rows. Report: " + reportFile);
    }

    public static MigrationResult migrate(Connection source, Connection destination) {
        boolean originalAutoCommit;
        try {
            originalAutoCommit = destination.getAutoCommit();
            ensureTablesExist(source, "H2 source");
            ensureTablesExist(destination, "MySQL destination");
            ensureTransactionalDestination(destination);
            ensureDestinationIsEmpty(destination);
            validateReferences(source, "H2 source");

            destination.setAutoCommit(false);
            Map<String, Long> copiedRows = new LinkedHashMap<>();
            try {
                for (TableSpec table : TABLES) {
                    copiedRows.put(table.name(), copyTable(source, destination, table));
                }

                validateCounts(source, destination, copiedRows);
                validateReferences(destination, "MySQL destination");
                destination.commit();
            } catch (Exception exception) {
                destination.rollback();
                if (exception instanceof MigrationException migrationException) {
                    throw migrationException;
                }
                throw new MigrationException("Migration failed and the MySQL transaction was rolled back.", exception);
            } finally {
                destination.setAutoCommit(originalAutoCommit);
            }

            return new MigrationResult(Collections.unmodifiableMap(new LinkedHashMap<>(copiedRows)));
        } catch (SQLException exception) {
            throw new MigrationException("Database validation failed during migration.", exception);
        }
    }

    private static Connection openH2(Path sourceFile) throws SQLException {
        String file = sourceFile.toString();
        if (file.endsWith(".mv.db")) {
            file = file.substring(0, file.length() - ".mv.db".length());
        }
        String url = "jdbc:h2:file:" + file.replace('\\', '/') + ";MODE=MySQL;ACCESS_MODE_DATA=r";
        return new JdbcConnection(url, new Properties(), null, null, false);
    }

    private static long copyTable(Connection source, Connection destination, TableSpec table) throws SQLException {
        List<String> selectColumns = sourceSelectColumns(source, table);
        String selectSql = "SELECT " + String.join(", ", selectColumns) + " FROM " + table.name() + " ORDER BY id";

        StringJoiner placeholders = new StringJoiner(", ");
        table.columns().forEach(ignored -> placeholders.add("?"));
        String insertSql = "INSERT INTO " + table.name() + " (" + String.join(", ", table.columns())
                + ") VALUES (" + placeholders + ")";

        long copied = 0;
        int pending = 0;
        try (Statement select = source.createStatement();
             ResultSet rows = select.executeQuery(selectSql);
             PreparedStatement insert = destination.prepareStatement(insertSql)) {
            ResultSetMetaData metadata = rows.getMetaData();
            while (rows.next()) {
                for (int column = 1; column <= table.columns().size(); column++) {
                    setValue(insert, column, rows, metadata.getColumnType(column));
                }
                insert.addBatch();
                copied++;
                pending++;
                if (pending >= BATCH_SIZE) {
                    insert.executeBatch();
                    pending = 0;
                }
            }
            if (pending > 0) {
                insert.executeBatch();
            }
        }
        return copied;
    }

    private static void setValue(PreparedStatement insert, int column, ResultSet rows, int sqlType) throws SQLException {
        Object value = rows.getObject(column);
        if (value == null) {
            insert.setNull(column, sqlType);
            return;
        }

        if (sqlType == Types.CLOB || sqlType == Types.NCLOB || sqlType == Types.LONGVARCHAR
                || sqlType == Types.LONGNVARCHAR) {
            insert.setString(column, rows.getString(column));
            return;
        }
        insert.setObject(column, value);
    }

    private static List<String> sourceSelectColumns(Connection source, TableSpec table) throws SQLException {
        Set<String> existing = new LinkedHashSet<>();
        try (Statement statement = source.createStatement();
             ResultSet rows = statement.executeQuery("SELECT * FROM " + table.name() + " WHERE 1 = 0")) {
            ResultSetMetaData metadata = rows.getMetaData();
            for (int column = 1; column <= metadata.getColumnCount(); column++) {
                existing.add(metadata.getColumnLabel(column).toLowerCase(Locale.ROOT));
            }
        }

        List<String> selected = new ArrayList<>();
        for (String column : table.columns()) {
            if (existing.contains(column)) {
                selected.add(column);
            } else if (table.name().equals("axplayerwarps_warps") && column.equals("warning_zone")) {
                selected.add("0 AS warning_zone");
            } else if (table.name().equals("axplayerwarps_warps") && column.equals("warning_reason")) {
                selected.add("CAST(NULL AS VARCHAR) AS warning_reason");
            } else {
                throw new MigrationException("H2 source is missing required column " + table.name() + "." + column + ".");
            }
        }
        return selected;
    }

    private static void ensureTablesExist(Connection connection, String label) throws SQLException {
        for (TableSpec table : TABLES) {
            try (Statement statement = connection.createStatement()) {
                statement.executeQuery("SELECT COUNT(*) FROM " + table.name());
            } catch (SQLException exception) {
                throw new MigrationException(label + " is missing table " + table.name() + ".", exception);
            }
        }
    }

    private static void ensureDestinationIsEmpty(Connection destination) throws SQLException {
        List<String> populated = new ArrayList<>();
        for (TableSpec table : TABLES) {
            long rows = count(destination, table.name());
            if (rows > 0) {
                populated.add(table.name() + "=" + rows);
            }
        }
        if (!populated.isEmpty()) {
            throw new MigrationException("MySQL destination is not empty: " + String.join(", ", populated)
                    + ". Migration was not started.");
        }
    }

    private static void ensureTransactionalDestination(Connection destination) throws SQLException {
        String product = destination.getMetaData().getDatabaseProductName().toLowerCase(Locale.ROOT);
        if (!product.contains("mysql") && !product.contains("mariadb")) {
            return;
        }

        List<String> nonTransactional = new ArrayList<>();
        String sql = "SELECT ENGINE FROM information_schema.TABLES WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = ?";
        for (TableSpec table : TABLES) {
            try (PreparedStatement statement = destination.prepareStatement(sql)) {
                statement.setString(1, table.name());
                try (ResultSet rows = statement.executeQuery()) {
                    if (!rows.next()) {
                        throw new MigrationException("Could not inspect the storage engine for " + table.name() + ".");
                    }
                    String engine = rows.getString(1);
                    if (!"innodb".equalsIgnoreCase(engine)) {
                        nonTransactional.add(table.name() + "=" + engine);
                    }
                }
            }
        }
        if (!nonTransactional.isEmpty()) {
            throw new MigrationException("MySQL destination contains non-transactional tables: "
                    + String.join(", ", nonTransactional) + ". Migration requires InnoDB for rollback safety.");
        }
    }

    private static void validateCounts(Connection source, Connection destination, Map<String, Long> copiedRows) throws SQLException {
        for (TableSpec table : TABLES) {
            long sourceRows = count(source, table.name());
            long destinationRows = count(destination, table.name());
            long copied = copiedRows.getOrDefault(table.name(), -1L);
            if (sourceRows != copied || destinationRows != copied) {
                throw new MigrationException("Row count mismatch for " + table.name() + ": source=" + sourceRows
                        + ", copied=" + copied + ", destination=" + destinationRows + ".");
            }
        }
    }

    private static void validateReferences(Connection connection, String label) throws SQLException {
        for (ReferenceSpec reference : REFERENCES) {
            String nullableCheck = reference.nullable() ? "child." + reference.column() + " IS NOT NULL AND " : "";
            String sql = "SELECT COUNT(*) FROM " + reference.childTable() + " child LEFT JOIN "
                    + reference.parentTable() + " parent ON child." + reference.column()
                    + " = parent.id WHERE " + nullableCheck + "parent.id IS NULL";
            try (Statement statement = connection.createStatement(); ResultSet rows = statement.executeQuery(sql)) {
                rows.next();
                long orphans = rows.getLong(1);
                if (orphans > 0) {
                    throw new MigrationException(label + " contains " + orphans + " orphan row(s): "
                            + reference.childTable() + "." + reference.column() + " -> " + reference.parentTable() + ".id.");
                }
            }
        }
    }

    private static long count(Connection connection, String table) throws SQLException {
        try (Statement statement = connection.createStatement(); ResultSet rows = statement.executeQuery("SELECT COUNT(*) FROM " + table)) {
            rows.next();
            return rows.getLong(1);
        }
    }

    private static void writeReport(Path reportFile, Path sourceFile, Path backupFile, MigrationResult result) {
        List<String> lines = new ArrayList<>();
        lines.add("AxPlayerWarps H2 to MySQL migration");
        lines.add("completed-at=" + LocalDateTime.now());
        lines.add("source=" + sourceFile);
        lines.add("backup=" + backupFile);
        lines.add("target=" + CONFIG.getString("database.address") + ":" + CONFIG.getString("database.port")
                + "/" + CONFIG.getString("database.database"));
        result.rowsByTable().forEach((table, rows) -> lines.add(table + "=" + rows));
        lines.add("total=" + result.totalRows());
        lines.add("status=committed");
        try {
            Files.write(reportFile, lines);
        } catch (IOException exception) {
            AxPlayerWarps.getInstance().getLogger().log(Level.WARNING,
                    "Migration committed, but the migration report could not be written: " + reportFile, exception);
        }
    }

    private static TableSpec table(String name, String... columns) {
        return new TableSpec(name, List.of(columns));
    }

    private static ReferenceSpec reference(String childTable, String column, String parentTable, boolean nullable) {
        return new ReferenceSpec(childTable, column, parentTable, nullable);
    }

    private record TableSpec(String name, List<String> columns) {
    }

    private record ReferenceSpec(String childTable, String column, String parentTable, boolean nullable) {
    }

    public record MigrationResult(Map<String, Long> rowsByTable) {
        public long totalRows() {
            return rowsByTable.values().stream().mapToLong(Long::longValue).sum();
        }
    }

    public static final class MigrationException extends RuntimeException {
        public MigrationException(String message) {
            super(message);
        }

        public MigrationException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
