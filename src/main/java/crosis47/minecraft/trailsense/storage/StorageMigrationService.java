package crosis47.minecraft.trailsense.storage;

import crosis47.minecraft.trailsense.config.StorageSettings;
import crosis47.minecraft.trailsense.config.StorageType;
import java.nio.file.Files;
import java.sql.SQLException;
import org.bukkit.plugin.java.JavaPlugin;

public final class StorageMigrationService {
    private final JavaPlugin plugin;

    public StorageMigrationService(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    public void migrateIfNeeded(StorageSettings targetSettings, JdbcStorageService targetStorage) throws SQLException {
        StorageType sourceType = opposite(targetSettings.type());
        StorageSettings sourceSettings = StorageSettings.from(plugin, sourceType).withoutDatabaseCreation();
        if (!shouldAttemptSource(sourceSettings)) {
            return;
        }

        try (JdbcStorageService sourceStorage = new JdbcStorageService(plugin, sourceSettings, false)) {
            sourceStorage.initialize();
            if (!sourceStorage.hasActivityData()) {
                return;
            }

            long sourceLastActive = sourceStorage.metadataLong(JdbcStorageService.METADATA_LAST_ACTIVE);
            long targetLastActive = targetStorage.metadataLong(JdbcStorageService.METADATA_LAST_ACTIVE);
            boolean targetHasData = targetStorage.hasActivityData();
            if (targetHasData && sourceLastActive <= targetLastActive) {
                return;
            }

            StorageSnapshot snapshot = sourceStorage.exportSnapshot();
            targetStorage.replaceWithSnapshot(snapshot);
            plugin.getLogger().info("Migrated " + snapshot.totalRows() + " TrailSense storage rows from "
                    + sourceSettings.displayName() + " to " + targetSettings.displayName() + ".");
        } catch (SQLException exception) {
            if (sourceSettings.type() == StorageType.MYSQL) {
                plugin.getLogger().warning("Could not check MySQL storage for migration: " + exception.getMessage());
                return;
            }
            throw exception;
        }
    }

    private boolean shouldAttemptSource(StorageSettings sourceSettings) {
        return switch (sourceSettings.type()) {
            case SQLITE -> Files.isRegularFile(sourceSettings.sqlitePath(plugin));
            case MYSQL -> sourceSettings.hasNonDefaultMysqlConnectionSettings();
        };
    }

    private StorageType opposite(StorageType storageType) {
        return switch (storageType) {
            case SQLITE -> StorageType.MYSQL;
            case MYSQL -> StorageType.SQLITE;
        };
    }
}
