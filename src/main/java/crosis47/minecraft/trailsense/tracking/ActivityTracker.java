package crosis47.minecraft.trailsense.tracking;

import crosis47.minecraft.trailsense.config.TrailSenseSettings;
import crosis47.minecraft.trailsense.model.ActivityType;
import crosis47.minecraft.trailsense.model.GridCell;
import crosis47.minecraft.trailsense.storage.JdbcStorageService;
import crosis47.minecraft.trailsense.storage.StorageBatch;
import java.sql.SQLException;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

public final class ActivityTracker {
    private final JavaPlugin plugin;
    private volatile JdbcStorageService storageService;
    private final ActivityBuffer buffer = new ActivityBuffer();
    private final Map<UUID, GridCell> lastTravelCells = new ConcurrentHashMap<>();
    private final Map<UUID, Long> lastTravelRecordTimes = new ConcurrentHashMap<>();
    private volatile TrailSenseSettings settings;

    public ActivityTracker(JavaPlugin plugin, TrailSenseSettings settings, JdbcStorageService storageService) {
        this.plugin = plugin;
        this.settings = settings;
        this.storageService = storageService;
    }

    public void updateSettings(TrailSenseSettings settings) {
        this.settings = settings;
        lastTravelCells.clear();
        lastTravelRecordTimes.clear();
        initializeOnlinePlayers();
    }

    public void updateStorageService(JdbcStorageService storageService) {
        this.storageService = storageService;
    }

    public void initializeOnlinePlayers() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            rememberCurrentCell(player);
        }
    }

    public void rememberCurrentCell(Player player) {
        TrailSenseSettings currentSettings = settings;
        Location location = player.getLocation();
        if (location.getWorld() == null || !currentSettings.isWorldEnabled(location.getWorld())) {
            lastTravelCells.remove(player.getUniqueId());
            return;
        }

        lastTravelCells.put(player.getUniqueId(), GridCell.from(location, currentSettings.gridSizeChunks()));
    }

    public void forgetPlayer(Player player) {
        UUID playerId = player.getUniqueId();
        lastTravelCells.remove(playerId);
        lastTravelRecordTimes.remove(playerId);
    }

    public void recordTravel(Player player, Location location) {
        TrailSenseSettings currentSettings = settings;
        if (!shouldRecord(player, location, ActivityType.TRAVEL, currentSettings)) {
            return;
        }

        GridCell cell = GridCell.from(location, currentSettings.gridSizeChunks());
        UUID playerId = player.getUniqueId();
        GridCell previousCell = lastTravelCells.put(playerId, cell);
        if (previousCell != null && previousCell.equals(cell)) {
            return;
        }

        long now = System.currentTimeMillis();
        long minIntervalMillis = currentSettings.minSecondsBetweenTravelRecords() * 1000L;
        Long lastTravelRecord = lastTravelRecordTimes.get(playerId);
        if (lastTravelRecord != null && now - lastTravelRecord < minIntervalMillis) {
            return;
        }

        lastTravelRecordTimes.put(playerId, now);
        record(player, cell, ActivityType.TRAVEL, currentSettings, now);
    }

    public void recordActivity(Player player, Location location, ActivityType activityType) {
        TrailSenseSettings currentSettings = settings;
        if (!shouldRecord(player, location, activityType, currentSettings)) {
            return;
        }

        GridCell cell = GridCell.from(location, currentSettings.gridSizeChunks());
        record(player, cell, activityType, currentSettings, System.currentTimeMillis());
    }

    public void sampleDwell() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            recordActivity(player, player.getLocation(), ActivityType.DWELL);
        }
    }

    public void flushBuffered() {
        StorageBatch batch = buffer.drain();
        if (batch.isEmpty()) {
            return;
        }

        try {
            storageService.flush(batch);
        } catch (SQLException exception) {
            buffer.restore(batch);
            plugin.getLogger().log(
                    Level.SEVERE,
                    "Failed to flush TrailSense activity; retained buffered activity for retry.",
                    exception
            );
        }
    }

    public void flushNow() {
        flushBuffered();
    }

    private boolean shouldRecord(
            Player player,
            Location location,
            ActivityType activityType,
            TrailSenseSettings currentSettings
    ) {
        if (location.getWorld() == null) {
            return false;
        }

        return currentSettings.isActivityEnabled(activityType)
                && currentSettings.isWorldEnabled(location.getWorld())
                && currentSettings.shouldTrackPlayer(player);
    }

    private void record(
            Player player,
            GridCell cell,
            ActivityType activityType,
            TrailSenseSettings currentSettings,
            long timestamp
    ) {
        long score = currentSettings.weight(activityType);
        buffer.record(player, cell, activityType, score, timestamp, currentSettings.trackPlayerBreakdown());
    }
}
