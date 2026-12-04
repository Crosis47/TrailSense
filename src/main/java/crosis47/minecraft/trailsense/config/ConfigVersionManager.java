package crosis47.minecraft.trailsense.config;

import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

public final class ConfigVersionManager {
    public static final int CURRENT_CONFIG_VERSION = 2;

    private ConfigVersionManager() {
    }

    public static void apply(JavaPlugin plugin) {
        plugin.saveDefaultConfig();
        plugin.reloadConfig();

        FileConfiguration config = plugin.getConfig();
        int storedVersion = config.isSet("config-version") ? config.getInt("config-version") : 0;
        if (storedVersion > CURRENT_CONFIG_VERSION) {
            plugin.getLogger().warning("This config.yml was written for a newer TrailSense config version ("
                    + storedVersion + "). Current version is " + CURRENT_CONFIG_VERSION + ".");
            return;
        }

        config.options().copyDefaults(true);
        if (storedVersion < CURRENT_CONFIG_VERSION) {
            migrate(config, storedVersion);
            config.set("config-version", CURRENT_CONFIG_VERSION);
            plugin.saveConfig();
            plugin.reloadConfig();
            plugin.getLogger().info("Updated config.yml to version " + CURRENT_CONFIG_VERSION + ".");
        }
    }

    private static void migrate(FileConfiguration config, int storedVersion) {
        if (storedVersion < 1) {
            config.set("config-version", CURRENT_CONFIG_VERSION);
        }

        if (storedVersion < 2 && config.isSet("performance.ignore-creative-spectator")) {
            boolean ignoreCreativeSpectator = config.getBoolean("performance.ignore-creative-spectator", false);
            config.set("performance.ignore-creative", ignoreCreativeSpectator);
            config.set("performance.ignore-spectator", ignoreCreativeSpectator);
            config.set("performance.ignore-creative-spectator", null);
        }
    }
}
