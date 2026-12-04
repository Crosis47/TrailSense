package crosis47.minecraft.trailsense.config;

import crosis47.minecraft.trailsense.model.ActivityType;
import java.util.EnumMap;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;
import org.bukkit.GameMode;
import org.bukkit.World;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

public final class TrailSenseSettings {
    private final Set<String> enabledWorlds;
    private final int gridSizeChunks;
    private final EnumMap<ActivityType, Boolean> enabledActivities;
    private final EnumMap<ActivityType, Integer> weights;
    private final int dwellIntervalSeconds;
    private final int minSecondsBetweenTravelRecords;
    private final StorageSettings storageSettings;
    private final boolean ignoreCreative;
    private final boolean ignoreSpectator;
    private final boolean trackPlayerBreakdown;

    private TrailSenseSettings(
            Set<String> enabledWorlds,
            int gridSizeChunks,
            EnumMap<ActivityType, Boolean> enabledActivities,
            EnumMap<ActivityType, Integer> weights,
            int dwellIntervalSeconds,
            int minSecondsBetweenTravelRecords,
            StorageSettings storageSettings,
            boolean ignoreCreative,
            boolean ignoreSpectator,
            boolean trackPlayerBreakdown
    ) {
        this.enabledWorlds = enabledWorlds;
        this.gridSizeChunks = gridSizeChunks;
        this.enabledActivities = enabledActivities;
        this.weights = weights;
        this.dwellIntervalSeconds = dwellIntervalSeconds;
        this.minSecondsBetweenTravelRecords = minSecondsBetweenTravelRecords;
        this.storageSettings = storageSettings;
        this.ignoreCreative = ignoreCreative;
        this.ignoreSpectator = ignoreSpectator;
        this.trackPlayerBreakdown = trackPlayerBreakdown;
    }

    public static TrailSenseSettings from(JavaPlugin plugin) {
        FileConfiguration config = plugin.getConfig();
        Set<String> enabledWorlds = config.getStringList("tracking.enabled-worlds").stream()
                .filter(value -> value != null && !value.isBlank())
                .map(value -> value.toLowerCase(Locale.ROOT))
                .collect(Collectors.toUnmodifiableSet());

        EnumMap<ActivityType, Boolean> enabledActivities = new EnumMap<>(ActivityType.class);
        EnumMap<ActivityType, Integer> weights = new EnumMap<>(ActivityType.class);
        for (ActivityType activityType : ActivityType.values()) {
            enabledActivities.put(
                    activityType,
                    config.getBoolean("tracking.activity." + activityType.configKey(), true)
            );
            weights.put(activityType, Math.max(0, config.getInt("weights." + activityType.configKey(), 1)));
        }

        return new TrailSenseSettings(
                enabledWorlds,
                Math.max(1, config.getInt("tracking.grid-size-chunks", 4)),
                enabledActivities,
                weights,
                Math.max(5, config.getInt("sampling.dwell-interval-seconds", 30)),
                Math.max(0, config.getInt("sampling.min-seconds-between-travel-records", 5)),
                StorageSettings.from(plugin),
                config.getBoolean("performance.ignore-creative", false),
                config.getBoolean("performance.ignore-spectator", false),
                config.getBoolean("privacy.track-player-breakdown", true)
        );
    }

    public boolean isWorldEnabled(World world) {
        return isWorldEnabled(world.getName());
    }

    public boolean isWorldEnabled(String worldName) {
        return enabledWorlds.isEmpty() || enabledWorlds.contains(worldName.toLowerCase(Locale.ROOT));
    }

    public boolean isActivityEnabled(ActivityType activityType) {
        return enabledActivities.getOrDefault(activityType, true);
    }

    public int weight(ActivityType activityType) {
        return weights.getOrDefault(activityType, 1);
    }

    public boolean shouldTrackPlayer(Player player) {
        if (!ignoreCreative && !ignoreSpectator) {
            return true;
        }

        GameMode gameMode = player.getGameMode();
        if (ignoreCreative && gameMode == GameMode.CREATIVE) {
            return false;
        }

        return !ignoreSpectator || gameMode != GameMode.SPECTATOR;
    }

    public int gridSizeChunks() {
        return gridSizeChunks;
    }

    public int dwellIntervalSeconds() {
        return dwellIntervalSeconds;
    }

    public int minSecondsBetweenTravelRecords() {
        return minSecondsBetweenTravelRecords;
    }

    public int flushIntervalSeconds() {
        return storageSettings.flushIntervalSeconds();
    }

    public StorageSettings storageSettings() {
        return storageSettings;
    }

    public boolean trackPlayerBreakdown() {
        return trackPlayerBreakdown;
    }
}
