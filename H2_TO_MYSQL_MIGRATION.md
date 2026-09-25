# H2 to MySQL Migration

AxPlayerWarps can perform a one-time, transactional migration from its existing H2 database to an empty MySQL database.

## Before starting

1. Stop the Minecraft server completely. Do not use `/reload` or a plugin reloader.
2. Back up the complete `plugins/AxPlayerWarps` directory.
3. Create an empty MySQL database and a user with access to it. Use `utf8mb4` for the database character set.
4. The destination must not contain AxPlayerWarps data. The migrator refuses a non-empty destination instead of merging or overwriting it.

## Configuration

Update `plugins/AxPlayerWarps/config.yml`:

```yaml
database:
  type: "mysql"
  address: 127.0.0.1
  port: 3306
  database: axplayerwarps
  username: axplayerwarps
  password: "replace-me"
  migration:
    h2-to-mysql:
      enabled: true
```

Start the server normally. Migration runs before AxPlayerWarps loads warps, commands, or event listeners.

## Safety behavior

- The source `data.mv.db` must exist.
- A timestamped H2 backup is written to `plugins/AxPlayerWarps/migration-backups` before connecting to the source.
- All 11 AxPlayerWarps tables are copied with their original IDs.
- MySQL tables must use InnoDB.
- Source and destination row counts and ID references are validated.
- Any copy or validation failure rolls back the MySQL transaction and stops AxPlayerWarps from enabling.
- The original H2 database is never deleted.
- After a successful commit, `database.migration.h2-to-mysql.enabled` is set back to `false`.
- A row-count report is written beside the H2 backup.

## Verification

Look for `H2 to MySQL migration committed successfully` in the console, then inspect the report under `migration-backups`.

Verify `/pwarp`, warp ownership, prices, owner earnings, favorites, ratings, visits, whitelist/blacklist entries, icons, categories, and warning-zone settings before removing any external backup.

## Recovery

If migration fails, stop the server and read the exception before retrying. The MySQL destination should remain empty after a rollback. If it contains data from another installation, use a new empty database rather than deleting or merging rows without reviewing them.

To return to H2, keep the server stopped, set `database.type` to `h2`, leave migration disabled, and retain the original `data.mv.db`.
