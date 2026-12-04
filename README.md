# TrailSense

TrailSense is a Paper plugin that tracks how players actually use a Minecraft world. It records meaningful activity into coarse grid cells, then turns that activity into reports admins can use for world cleanup, active-area review, and future map/export intelligence.

## Phase 1 Features

- Configurable grid-cell activity tracking
- Travel tracking when players enter a new grid cell
- Scheduled dwell sampling
- Build, mine, container, and death activity tracking
- SQLite or MySQL-compatible storage with buffered async flushes
- Admin reports for top areas, current-area inspection, and player activity

## Commands

- `/trailsense top [world] [limit]`
- `/trailsense inspect`
- `/trailsense player <name> [limit]`
- `/trailsense reload`

Alias: `/tsense`

## Build

Requires Java 25.

```shell
mvn package
```

The plugin jar is created at `target/trailsense-0.1.0.jar`.

## Storage

TrailSense uses the JDBC drivers provided by Paper/server runtime and does not bundle database drivers. SQLite is the default. Set `storage.type` to `mysql` and fill in the matching connection section to use MySQL or a MySQL-compatible server such as MariaDB.

MySQL table names use a configurable `table-prefix`, defaulting to blank. TrailSense can also create the configured MySQL database on startup when `create-database` is enabled.

When switching `storage.type` between `sqlite` and `mysql`, TrailSense migrates existing aggregate data into the newly selected backend. Source data is copied into the target tables and the original storage is left intact.
