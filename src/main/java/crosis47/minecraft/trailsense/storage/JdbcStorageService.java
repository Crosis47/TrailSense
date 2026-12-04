package crosis47.minecraft.trailsense.storage;

import crosis47.minecraft.trailsense.config.StorageSettings;
import crosis47.minecraft.trailsense.config.StorageType;
import crosis47.minecraft.trailsense.model.ActivityType;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Optional;
import org.bukkit.plugin.java.JavaPlugin;

public final class JdbcStorageService implements AutoCloseable {
    public static final String METADATA_STORAGE_TYPE = "storage-type";
    public static final String METADATA_LAST_ACTIVE = "last-active-ms";
    private static final int CONNECTION_VALIDATION_TIMEOUT_SECONDS = 2;

    private final JavaPlugin plugin;
    private final StorageSettings settings;
    private final boolean allowDatabaseCreation;
    private final String metadataTable;
    private final String activityCellsTable;
    private final String playerActivityCellsTable;
    private final String dailyActivityTable;
    private Connection connection;

    public JdbcStorageService(JavaPlugin plugin, StorageSettings settings) throws SQLException {
        this(plugin, settings, true);
    }

    public JdbcStorageService(JavaPlugin plugin, StorageSettings settings, boolean allowDatabaseCreation) throws SQLException {
        this.plugin = plugin;
        this.settings = settings;
        this.allowDatabaseCreation = allowDatabaseCreation;
        this.metadataTable = resolveTableName("trailsense_metadata");
        this.activityCellsTable = resolveTableName("activity_cells");
        this.playerActivityCellsTable = resolveTableName("player_activity_cells");
        this.dailyActivityTable = resolveTableName("daily_activity");
    }

    public synchronized void initialize() throws SQLException {
        plugin.getDataFolder().mkdirs();
        loadDriver();
        openConnection();
    }

    private void prepareConnection() throws SQLException {
        try (Statement statement = connection.createStatement()) {
            if (settings.type() == StorageType.SQLITE) {
                statement.execute("PRAGMA journal_mode=WAL");
                statement.execute("PRAGMA synchronous=NORMAL");
            }

            for (String schemaStatement : tableSchemaStatements()) {
                statement.execute(schemaStatement);
            }
        }
        createIndexes();
    }

    public synchronized void flush(StorageBatch batch) throws SQLException {
        if (batch.isEmpty()) {
            return;
        }

        runInTransaction(() -> {
            flushCells(batch.cells());
            flushPlayers(batch.players());
            flushDaily(batch.days());
        });
    }

    public synchronized List<CellReport> findTopCells(String world, int limit) throws SQLException {
        ensureConnection();
        String sql = world == null || world.isBlank()
                ? selectCellColumnsSql() + " ORDER BY score_total DESC LIMIT ?"
                : selectCellColumnsSql() + " WHERE world = ? ORDER BY score_total DESC LIMIT ?";

        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            if (world == null || world.isBlank()) {
                statement.setInt(1, limit);
            } else {
                statement.setString(1, world);
                statement.setInt(2, limit);
            }
            try (ResultSet resultSet = statement.executeQuery()) {
                List<CellReport> reports = new ArrayList<>();
                while (resultSet.next()) {
                    reports.add(readCellReport(resultSet));
                }
                return reports;
            }
        }
    }

    public synchronized Optional<CellReport> findCell(String world, int cellX, int cellZ) throws SQLException {
        ensureConnection();
        String sql = selectCellColumnsSql() + " WHERE world = ? AND cell_x = ? AND cell_z = ?";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, world);
            statement.setInt(2, cellX);
            statement.setInt(3, cellZ);
            try (ResultSet resultSet = statement.executeQuery()) {
                if (!resultSet.next()) {
                    return Optional.empty();
                }
                return Optional.of(readCellReport(resultSet));
            }
        }
    }

    public synchronized List<PlayerCellReport> findTopPlayerCells(String playerName, int limit) throws SQLException {
        ensureConnection();
        String sql = """
                SELECT player_uuid, player_name, world, cell_x, cell_z, score_total, last_seen
                FROM %s
                WHERE LOWER(player_name) = LOWER(?)
                ORDER BY score_total DESC
                LIMIT ?
                """.formatted(playerActivityCellsTable);
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, playerName);
            statement.setInt(2, limit);
            try (ResultSet resultSet = statement.executeQuery()) {
                List<PlayerCellReport> reports = new ArrayList<>();
                while (resultSet.next()) {
                    reports.add(new PlayerCellReport(
                            resultSet.getString("player_uuid"),
                            resultSet.getString("player_name"),
                            resultSet.getString("world"),
                            resultSet.getInt("cell_x"),
                            resultSet.getInt("cell_z"),
                            resultSet.getLong("score_total"),
                            resultSet.getLong("last_seen")
                    ));
                }
                return reports;
            }
        }
    }

    public StorageSettings settings() {
        return settings;
    }

    public synchronized boolean hasActivityData() throws SQLException {
        ensureConnection();
        return countRows(activityCellsTable) + countRows(playerActivityCellsTable) + countRows(dailyActivityTable) > 0;
    }

    public synchronized long metadataLong(String key) throws SQLException {
        String value = metadataValue(key);
        if (value == null || value.isBlank()) {
            return 0L;
        }

        try {
            return Long.parseLong(value);
        } catch (NumberFormatException exception) {
            return 0L;
        }
    }

    public synchronized String metadataValue(String key) throws SQLException {
        ensureConnection();
        String sql = "SELECT metadata_value FROM " + metadataTable + " WHERE metadata_key = ?";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, key);
            try (ResultSet resultSet = statement.executeQuery()) {
                if (!resultSet.next()) {
                    return null;
                }
                return resultSet.getString("metadata_value");
            }
        }
    }

    public synchronized void markActive(StorageType storageType) throws SQLException {
        ensureConnection();
        setMetadata(METADATA_STORAGE_TYPE, storageType.name().toLowerCase());
        setMetadata(METADATA_LAST_ACTIVE, Long.toString(System.currentTimeMillis()));
    }

    public synchronized StorageSnapshot exportSnapshot() throws SQLException {
        ensureConnection();
        return new StorageSnapshot(
                readAllCells(),
                readAllPlayerCells(),
                readAllDailyActivity()
        );
    }

    public synchronized void replaceWithSnapshot(StorageSnapshot snapshot) throws SQLException {
        runInTransaction(() -> {
            try (Statement statement = connection.createStatement()) {
                statement.executeUpdate("DELETE FROM " + dailyActivityTable);
                statement.executeUpdate("DELETE FROM " + playerActivityCellsTable);
                statement.executeUpdate("DELETE FROM " + activityCellsTable);
            }
            insertCells(snapshot.cells());
            insertPlayers(snapshot.players());
            insertDaily(snapshot.days());
        });
    }

    @Override
    public synchronized void close() throws SQLException {
        Connection currentConnection = connection;
        connection = null;
        if (currentConnection != null && !currentConnection.isClosed()) {
            currentConnection.close();
        }
    }

    private void loadDriver() throws SQLException {
        try {
            Class.forName(settings.driverClassName());
        } catch (ClassNotFoundException exception) {
            throw new SQLException(settings.displayName() + " JDBC driver was not found. TrailSense does not bundle "
                    + "JDBC drivers; use the driver provided by Paper or the server runtime.", exception);
        }
    }

    private Connection createConnection() throws SQLException {
        if (settings.type().isMysqlCompatible() && allowDatabaseCreation && settings.createDatabase()) {
            createMysqlDatabaseIfMissing();
        }

        String jdbcUrl = settings.jdbcUrl(plugin);
        if (settings.usesCredentials()) {
            return DriverManager.getConnection(jdbcUrl, settings.username(), settings.password());
        }
        return DriverManager.getConnection(jdbcUrl);
    }

    private void ensureConnection() throws SQLException {
        if (isConnectionUsable()) {
            return;
        }

        plugin.getLogger().warning("TrailSense storage connection is unavailable; reconnecting to "
                + settings.displayName() + ".");
        openConnection();
    }

    private boolean isConnectionUsable() {
        try {
            return connection != null
                    && !connection.isClosed()
                    && connection.isValid(CONNECTION_VALIDATION_TIMEOUT_SECONDS);
        } catch (SQLException exception) {
            return false;
        }
    }

    private void openConnection() throws SQLException {
        closeConnectionQuietly();
        connection = createConnection();
        try {
            prepareConnection();
        } catch (SQLException exception) {
            closeConnectionQuietly();
            throw exception;
        }
    }

    private void runInTransaction(SqlOperation operation) throws SQLException {
        ensureConnection();
        boolean previousAutoCommit;
        try {
            previousAutoCommit = connection.getAutoCommit();
            connection.setAutoCommit(false);
        } catch (SQLException exception) {
            closeConnectionQuietly();
            throw exception;
        }

        try {
            operation.run();
            connection.commit();
        } catch (SQLException exception) {
            rollbackQuietly();
            closeConnectionQuietly();
            throw exception;
        } finally {
            restoreAutoCommit(previousAutoCommit);
        }
    }

    private void rollbackQuietly() {
        try {
            if (connection != null && !connection.isClosed()) {
                connection.rollback();
            }
        } catch (SQLException ignored) {
            // The connection is already unusable; a fresh one will be opened on the next operation.
        }
    }

    private void restoreAutoCommit(boolean previousAutoCommit) {
        try {
            if (connection != null && !connection.isClosed()) {
                connection.setAutoCommit(previousAutoCommit);
            }
        } catch (SQLException exception) {
            closeConnectionQuietly();
        }
    }

    private void closeConnectionQuietly() {
        try {
            close();
        } catch (SQLException ignored) {
            connection = null;
        }
    }

    private void createMysqlDatabaseIfMissing() throws SQLException {
        String databaseName = validatedMysqlIdentifier(settings.database(), "database");
        try (Connection serverConnection = DriverManager.getConnection(
                settings.serverJdbcUrl(),
                settings.username(),
                settings.password()
        );
             Statement statement = serverConnection.createStatement()) {
            statement.execute("CREATE DATABASE IF NOT EXISTS " + quoteIdentifier(databaseName)
                    + " CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci");
        }
    }

    private String resolveTableName(String baseTableName) throws SQLException {
        String tablePrefix = settings.tablePrefix() == null ? "" : settings.tablePrefix();
        String tableName = settings.type().isMysqlCompatible()
                ? tablePrefix + baseTableName
                : baseTableName;
        return validatedMysqlIdentifier(tableName, "table name");
    }

    private String validatedMysqlIdentifier(String value, String label) throws SQLException {
        if (value == null || value.isBlank()) {
            throw new SQLException("Invalid TrailSense MySQL " + label + ": value cannot be blank.");
        }
        if (!value.matches("[A-Za-z0-9_]+")) {
            throw new SQLException("Invalid TrailSense MySQL " + label + " '" + value
                    + "'. Use only letters, numbers, and underscores.");
        }
        if (value.length() > 64) {
            throw new SQLException("Invalid TrailSense MySQL " + label + " '" + value
                    + "'. MySQL identifiers must be 64 characters or fewer.");
        }
        return value;
    }

    private String quoteIdentifier(String identifier) {
        return "`" + identifier + "`";
    }

    private String selectCellColumnsSql() {
        return """
                SELECT world, cell_x, cell_z, score_total,
                    score_travel, score_dwell, score_build, score_mine, score_container, score_death,
                    first_seen, last_seen
                FROM %s
                """.formatted(activityCellsTable);
    }

    private List<String> tableSchemaStatements() {
        if (settings.type().isMysqlCompatible()) {
            return mysqlTableSchemaStatements();
        }
        return sqliteTableSchemaStatements();
    }

    private List<String> sqliteTableSchemaStatements() {
        return List.of(
                """
                CREATE TABLE IF NOT EXISTS %s (
                    metadata_key TEXT NOT NULL PRIMARY KEY,
                    metadata_value TEXT NOT NULL
                )
                """.formatted(metadataTable),
                """
                CREATE TABLE IF NOT EXISTS %s (
                    world TEXT NOT NULL,
                    cell_x INTEGER NOT NULL,
                    cell_z INTEGER NOT NULL,
                    score_total INTEGER NOT NULL DEFAULT 0,
                    score_travel INTEGER NOT NULL DEFAULT 0,
                    score_dwell INTEGER NOT NULL DEFAULT 0,
                    score_build INTEGER NOT NULL DEFAULT 0,
                    score_mine INTEGER NOT NULL DEFAULT 0,
                    score_container INTEGER NOT NULL DEFAULT 0,
                    score_death INTEGER NOT NULL DEFAULT 0,
                    first_seen INTEGER NOT NULL,
                    last_seen INTEGER NOT NULL,
                    PRIMARY KEY (world, cell_x, cell_z)
                )
                """.formatted(activityCellsTable),
                """
                CREATE TABLE IF NOT EXISTS %s (
                    player_uuid TEXT NOT NULL,
                    player_name TEXT NOT NULL,
                    world TEXT NOT NULL,
                    cell_x INTEGER NOT NULL,
                    cell_z INTEGER NOT NULL,
                    score_total INTEGER NOT NULL DEFAULT 0,
                    last_seen INTEGER NOT NULL,
                    PRIMARY KEY (player_uuid, world, cell_x, cell_z)
                )
                """.formatted(playerActivityCellsTable),
                """
                CREATE TABLE IF NOT EXISTS %s (
                    activity_date TEXT NOT NULL,
                    world TEXT NOT NULL,
                    cell_x INTEGER NOT NULL,
                    cell_z INTEGER NOT NULL,
                    score_total INTEGER NOT NULL DEFAULT 0,
                    PRIMARY KEY (activity_date, world, cell_x, cell_z)
                )
                """.formatted(dailyActivityTable)
        );
    }

    private List<String> mysqlTableSchemaStatements() {
        return List.of(
                """
                CREATE TABLE IF NOT EXISTS %s (
                    metadata_key VARCHAR(64) NOT NULL PRIMARY KEY,
                    metadata_value VARCHAR(255) NOT NULL
                )
                """.formatted(metadataTable),
                """
                CREATE TABLE IF NOT EXISTS %s (
                    world VARCHAR(255) NOT NULL,
                    cell_x INT NOT NULL,
                    cell_z INT NOT NULL,
                    score_total BIGINT NOT NULL DEFAULT 0,
                    score_travel BIGINT NOT NULL DEFAULT 0,
                    score_dwell BIGINT NOT NULL DEFAULT 0,
                    score_build BIGINT NOT NULL DEFAULT 0,
                    score_mine BIGINT NOT NULL DEFAULT 0,
                    score_container BIGINT NOT NULL DEFAULT 0,
                    score_death BIGINT NOT NULL DEFAULT 0,
                    first_seen BIGINT NOT NULL,
                    last_seen BIGINT NOT NULL,
                    PRIMARY KEY (world, cell_x, cell_z)
                )
                """.formatted(activityCellsTable),
                """
                CREATE TABLE IF NOT EXISTS %s (
                    player_uuid VARCHAR(36) NOT NULL,
                    player_name VARCHAR(16) NOT NULL,
                    world VARCHAR(255) NOT NULL,
                    cell_x INT NOT NULL,
                    cell_z INT NOT NULL,
                    score_total BIGINT NOT NULL DEFAULT 0,
                    last_seen BIGINT NOT NULL,
                    PRIMARY KEY (player_uuid, world, cell_x, cell_z)
                )
                """.formatted(playerActivityCellsTable),
                """
                CREATE TABLE IF NOT EXISTS %s (
                    activity_date VARCHAR(10) NOT NULL,
                    world VARCHAR(255) NOT NULL,
                    cell_x INT NOT NULL,
                    cell_z INT NOT NULL,
                    score_total BIGINT NOT NULL DEFAULT 0,
                    PRIMARY KEY (activity_date, world, cell_x, cell_z)
                )
                """.formatted(dailyActivityTable)
        );
    }

    private void createIndexes() throws SQLException {
        if (settings.type().isMysqlCompatible()) {
            createMysqlIndexIfMissing(
                    activityCellsTable,
                    "idx_activity_cells_score",
                    "CREATE INDEX idx_activity_cells_score ON " + activityCellsTable + " (score_total)"
            );
            createMysqlIndexIfMissing(
                    activityCellsTable,
                    "idx_activity_cells_last_seen",
                    "CREATE INDEX idx_activity_cells_last_seen ON " + activityCellsTable + " (last_seen)"
            );
            createMysqlIndexIfMissing(
                    playerActivityCellsTable,
                    "idx_player_activity_name",
                    "CREATE INDEX idx_player_activity_name ON " + playerActivityCellsTable + " (player_name, score_total)"
            );
            return;
        }

        try (Statement statement = connection.createStatement()) {
            statement.execute("CREATE INDEX IF NOT EXISTS idx_activity_cells_score ON " + activityCellsTable + " (score_total)");
            statement.execute("CREATE INDEX IF NOT EXISTS idx_activity_cells_last_seen ON " + activityCellsTable + " (last_seen)");
            statement.execute("CREATE INDEX IF NOT EXISTS idx_player_activity_name ON " + playerActivityCellsTable + " (player_name, score_total)");
        }
    }

    private void createMysqlIndexIfMissing(String tableName, String indexName, String createSql) throws SQLException {
        String sql = """
                SELECT COUNT(1)
                FROM INFORMATION_SCHEMA.STATISTICS
                WHERE TABLE_SCHEMA = DATABASE()
                    AND TABLE_NAME = ?
                    AND INDEX_NAME = ?
                """;
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, tableName);
            statement.setString(2, indexName);
            try (ResultSet resultSet = statement.executeQuery()) {
                if (resultSet.next() && resultSet.getLong(1) > 0) {
                    return;
                }
            }
        }

        try (Statement statement = connection.createStatement()) {
            statement.execute(createSql);
        }
    }

    private long countRows(String tableName) throws SQLException {
        try (Statement statement = connection.createStatement();
             ResultSet resultSet = statement.executeQuery("SELECT COUNT(*) FROM " + tableName)) {
            if (!resultSet.next()) {
                return 0L;
            }
            return resultSet.getLong(1);
        }
    }

    private void setMetadata(String key, String value) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(metadataUpsertSql())) {
            statement.setString(1, key);
            statement.setString(2, value);
            statement.executeUpdate();
        }
    }

    private String metadataUpsertSql() {
        if (settings.type().isMysqlCompatible()) {
            return """
                    INSERT INTO %s (metadata_key, metadata_value)
                    VALUES (?, ?)
                    ON DUPLICATE KEY UPDATE
                        metadata_value = VALUES(metadata_value)
                    """.formatted(metadataTable);
        }

        return """
                INSERT INTO %s (metadata_key, metadata_value)
                VALUES (?, ?)
                ON CONFLICT(metadata_key) DO UPDATE SET
                    metadata_value = excluded.metadata_value
                """.formatted(metadataTable);
    }

    private List<CellReport> readAllCells() throws SQLException {
        try (Statement statement = connection.createStatement();
             ResultSet resultSet = statement.executeQuery(selectCellColumnsSql())) {
            List<CellReport> reports = new ArrayList<>();
            while (resultSet.next()) {
                reports.add(readCellReport(resultSet));
            }
            return reports;
        }
    }

    private List<PlayerCellReport> readAllPlayerCells() throws SQLException {
        String sql = """
                SELECT player_uuid, player_name, world, cell_x, cell_z, score_total, last_seen
                FROM %s
                """.formatted(playerActivityCellsTable);
        try (Statement statement = connection.createStatement();
             ResultSet resultSet = statement.executeQuery(sql)) {
            List<PlayerCellReport> reports = new ArrayList<>();
            while (resultSet.next()) {
                reports.add(new PlayerCellReport(
                        resultSet.getString("player_uuid"),
                        resultSet.getString("player_name"),
                        resultSet.getString("world"),
                        resultSet.getInt("cell_x"),
                        resultSet.getInt("cell_z"),
                        resultSet.getLong("score_total"),
                        resultSet.getLong("last_seen")
                ));
            }
            return reports;
        }
    }

    private List<DailyActivityReport> readAllDailyActivity() throws SQLException {
        String sql = """
                SELECT activity_date, world, cell_x, cell_z, score_total
                FROM %s
                """.formatted(dailyActivityTable);
        try (Statement statement = connection.createStatement();
             ResultSet resultSet = statement.executeQuery(sql)) {
            List<DailyActivityReport> reports = new ArrayList<>();
            while (resultSet.next()) {
                reports.add(new DailyActivityReport(
                        resultSet.getString("activity_date"),
                        resultSet.getString("world"),
                        resultSet.getInt("cell_x"),
                        resultSet.getInt("cell_z"),
                        resultSet.getLong("score_total")
                ));
            }
            return reports;
        }
    }

    private void insertCells(List<CellReport> cells) throws SQLException {
        String sql = """
                INSERT INTO %s (
                    world, cell_x, cell_z, score_total,
                    score_travel, score_dwell, score_build, score_mine, score_container, score_death,
                    first_seen, last_seen
                )
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """.formatted(activityCellsTable);
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            for (CellReport cell : cells) {
                statement.setString(1, cell.world());
                statement.setInt(2, cell.cellX());
                statement.setInt(3, cell.cellZ());
                statement.setLong(4, cell.scoreTotal());
                statement.setLong(5, cell.score(ActivityType.TRAVEL));
                statement.setLong(6, cell.score(ActivityType.DWELL));
                statement.setLong(7, cell.score(ActivityType.BUILD));
                statement.setLong(8, cell.score(ActivityType.MINE));
                statement.setLong(9, cell.score(ActivityType.CONTAINER));
                statement.setLong(10, cell.score(ActivityType.DEATH));
                statement.setLong(11, cell.firstSeen());
                statement.setLong(12, cell.lastSeen());
                statement.addBatch();
            }
            statement.executeBatch();
        }
    }

    private void insertPlayers(List<PlayerCellReport> players) throws SQLException {
        String sql = """
                INSERT INTO %s (
                    player_uuid, player_name, world, cell_x, cell_z, score_total, last_seen
                )
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """.formatted(playerActivityCellsTable);
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            for (PlayerCellReport player : players) {
                statement.setString(1, player.playerUuid());
                statement.setString(2, player.playerName());
                statement.setString(3, player.world());
                statement.setInt(4, player.cellX());
                statement.setInt(5, player.cellZ());
                statement.setLong(6, player.scoreTotal());
                statement.setLong(7, player.lastSeen());
                statement.addBatch();
            }
            statement.executeBatch();
        }
    }

    private void insertDaily(List<DailyActivityReport> days) throws SQLException {
        String sql = """
                INSERT INTO %s (
                    activity_date, world, cell_x, cell_z, score_total
                )
                VALUES (?, ?, ?, ?, ?)
                """.formatted(dailyActivityTable);
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            for (DailyActivityReport day : days) {
                statement.setString(1, day.activityDate());
                statement.setString(2, day.world());
                statement.setInt(3, day.cellX());
                statement.setInt(4, day.cellZ());
                statement.setLong(5, day.scoreTotal());
                statement.addBatch();
            }
            statement.executeBatch();
        }
    }

    private void flushCells(List<CellActivityAccumulator> cells) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(cellUpsertSql())) {
            for (CellActivityAccumulator cell : cells) {
                statement.setString(1, cell.world());
                statement.setInt(2, cell.cellX());
                statement.setInt(3, cell.cellZ());
                statement.setLong(4, cell.scoreTotal());
                statement.setLong(5, cell.score(ActivityType.TRAVEL));
                statement.setLong(6, cell.score(ActivityType.DWELL));
                statement.setLong(7, cell.score(ActivityType.BUILD));
                statement.setLong(8, cell.score(ActivityType.MINE));
                statement.setLong(9, cell.score(ActivityType.CONTAINER));
                statement.setLong(10, cell.score(ActivityType.DEATH));
                statement.setLong(11, cell.firstSeen());
                statement.setLong(12, cell.lastSeen());
                statement.addBatch();
            }
            statement.executeBatch();
        }
    }

    private void flushPlayers(List<PlayerActivityAccumulator> players) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(playerUpsertSql())) {
            for (PlayerActivityAccumulator player : players) {
                statement.setString(1, player.playerUuid());
                statement.setString(2, player.playerName());
                statement.setString(3, player.world());
                statement.setInt(4, player.cellX());
                statement.setInt(5, player.cellZ());
                statement.setLong(6, player.scoreTotal());
                statement.setLong(7, player.lastSeen());
                statement.addBatch();
            }
            statement.executeBatch();
        }
    }

    private void flushDaily(List<DailyActivityAccumulator> days) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(dailyUpsertSql())) {
            for (DailyActivityAccumulator day : days) {
                statement.setString(1, day.activityDate());
                statement.setString(2, day.world());
                statement.setInt(3, day.cellX());
                statement.setInt(4, day.cellZ());
                statement.setLong(5, day.scoreTotal());
                statement.addBatch();
            }
            statement.executeBatch();
        }
    }

    private String cellUpsertSql() {
        if (settings.type().isMysqlCompatible()) {
            return """
                    INSERT INTO activity_cells (
                        world, cell_x, cell_z, score_total,
                        score_travel, score_dwell, score_build, score_mine, score_container, score_death,
                        first_seen, last_seen
                    )
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    ON DUPLICATE KEY UPDATE
                        score_total = score_total + VALUES(score_total),
                        score_travel = score_travel + VALUES(score_travel),
                        score_dwell = score_dwell + VALUES(score_dwell),
                        score_build = score_build + VALUES(score_build),
                        score_mine = score_mine + VALUES(score_mine),
                        score_container = score_container + VALUES(score_container),
                        score_death = score_death + VALUES(score_death),
                        first_seen = LEAST(first_seen, VALUES(first_seen)),
                        last_seen = GREATEST(last_seen, VALUES(last_seen))
                    """.replace("activity_cells", activityCellsTable);
        }

        return """
                INSERT INTO %s (
                    world, cell_x, cell_z, score_total,
                    score_travel, score_dwell, score_build, score_mine, score_container, score_death,
                    first_seen, last_seen
                )
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT(world, cell_x, cell_z) DO UPDATE SET
                    score_total = score_total + excluded.score_total,
                    score_travel = score_travel + excluded.score_travel,
                    score_dwell = score_dwell + excluded.score_dwell,
                    score_build = score_build + excluded.score_build,
                    score_mine = score_mine + excluded.score_mine,
                    score_container = score_container + excluded.score_container,
                    score_death = score_death + excluded.score_death,
                    first_seen = MIN(first_seen, excluded.first_seen),
                    last_seen = MAX(last_seen, excluded.last_seen)
                """.formatted(activityCellsTable);
    }

    private String playerUpsertSql() {
        if (settings.type().isMysqlCompatible()) {
            return """
                    INSERT INTO player_activity_cells (
                        player_uuid, player_name, world, cell_x, cell_z, score_total, last_seen
                    )
                    VALUES (?, ?, ?, ?, ?, ?, ?)
                    ON DUPLICATE KEY UPDATE
                        player_name = VALUES(player_name),
                        score_total = score_total + VALUES(score_total),
                        last_seen = GREATEST(last_seen, VALUES(last_seen))
                    """.replace("player_activity_cells", playerActivityCellsTable);
        }

        return """
                INSERT INTO %s (
                    player_uuid, player_name, world, cell_x, cell_z, score_total, last_seen
                )
                VALUES (?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT(player_uuid, world, cell_x, cell_z) DO UPDATE SET
                    player_name = excluded.player_name,
                    score_total = score_total + excluded.score_total,
                    last_seen = MAX(last_seen, excluded.last_seen)
                """.formatted(playerActivityCellsTable);
    }

    private String dailyUpsertSql() {
        if (settings.type().isMysqlCompatible()) {
            return """
                    INSERT INTO daily_activity (
                        activity_date, world, cell_x, cell_z, score_total
                    )
                    VALUES (?, ?, ?, ?, ?)
                    ON DUPLICATE KEY UPDATE
                        score_total = score_total + VALUES(score_total)
                    """.replace("daily_activity", dailyActivityTable);
        }

        return """
                INSERT INTO %s (
                    activity_date, world, cell_x, cell_z, score_total
                )
                VALUES (?, ?, ?, ?, ?)
                ON CONFLICT(activity_date, world, cell_x, cell_z) DO UPDATE SET
                    score_total = score_total + excluded.score_total
                """.formatted(dailyActivityTable);
    }

    private CellReport readCellReport(ResultSet resultSet) throws SQLException {
        EnumMap<ActivityType, Long> scores = new EnumMap<>(ActivityType.class);
        for (ActivityType activityType : ActivityType.values()) {
            scores.put(activityType, resultSet.getLong(activityType.columnName()));
        }

        return new CellReport(
                resultSet.getString("world"),
                resultSet.getInt("cell_x"),
                resultSet.getInt("cell_z"),
                resultSet.getLong("score_total"),
                scores,
                resultSet.getLong("first_seen"),
                resultSet.getLong("last_seen")
        );
    }

    @FunctionalInterface
    private interface SqlOperation {
        void run() throws SQLException;
    }
}
