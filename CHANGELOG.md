# Changelog

## 0.1.0

- Initial TrailSense MVP.
- Targeted Paper `26.1.2.build.63-stable` with Java 25.
- Removed bundled SQLite JDBC shading and now use Paper/server-provided JDBC drivers.
- Added configurable `sqlite` and `mysql` storage backends.
- Added configurable MySQL table prefixes, defaulting to blank.
- Added optional MySQL database creation on startup when the configured database does not exist.
- Added automatic storage migration when switching between SQLite and MySQL.
- Added config file versioning with automatic default-key backfill for future migrations.
- Split the old creative/spectator tracking ignore option into separate `ignore-creative` and `ignore-spectator` settings.
- Added JDBC connection validation and reconnect handling for stale MySQL connections.
- Retained buffered activity for retry when a database flush fails.
- Added grid-cell tracking for travel, dwell, build, mine, container, and death activity.
- Added JDBC-backed aggregate storage with buffered async flushes.
- Added `/trailsense top`, `/trailsense inspect`, `/trailsense player`, and `/trailsense reload`.
- Added configurable worlds, activity toggles, weights, sampling, storage, performance, and privacy options.
