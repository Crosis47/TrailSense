package crosis47.minecraft.trailsense;

import crosis47.minecraft.trailsense.command.TrailSenseCommand;
import crosis47.minecraft.trailsense.config.ConfigVersionManager;
import crosis47.minecraft.trailsense.config.TrailSenseSettings;
import crosis47.minecraft.trailsense.listener.ActivityListener;
import crosis47.minecraft.trailsense.storage.JdbcStorageService;
import crosis47.minecraft.trailsense.storage.StorageMigrationService;
import crosis47.minecraft.trailsense.tracking.ActivityTracker;
import java.sql.SQLException;
import org.bukkit.command.PluginCommand;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

public final class TrailSensePlugin extends JavaPlugin {
    private TrailSenseSettings settings;
    private JdbcStorageService storageService;
    private ActivityTracker activityTracker;
    private BukkitTask dwellTask;
    private BukkitTask flushTask;

    @Override
    public void onEnable() {
        ConfigVersionManager.apply(this);
        settings = TrailSenseSettings.from(this);
        try {
            storageService = createStorageService(settings);
        } catch (SQLException exception) {
            getLogger().severe("Failed to initialize TrailSense storage: " + exception.getMessage());
            exception.printStackTrace();
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        activityTracker = new ActivityTracker(this, settings, storageService);
        activityTracker.initializeOnlinePlayers();

        getServer().getPluginManager().registerEvents(new ActivityListener(activityTracker), this);
        registerCommand();
        startTasks();
        getLogger().info("TrailSense enabled with " + settings.gridSizeChunks() + "x" + settings.gridSizeChunks()
                + " chunk grid cells.");
    }

    @Override
    public void onDisable() {
        stopTasks();
        if (activityTracker != null) {
            activityTracker.flushNow();
        }
        closeStorageService(storageService);
        storageService = null;
    }

    public boolean reloadTrailSense() {
        stopTasks();
        if (activityTracker != null) {
            activityTracker.flushNow();
        }
        ConfigVersionManager.apply(this);
        TrailSenseSettings newSettings = TrailSenseSettings.from(this);
        JdbcStorageService newStorageService;
        try {
            newStorageService = createStorageService(newSettings);
        } catch (SQLException exception) {
            getLogger().severe("Failed to initialize TrailSense storage after reload: " + exception.getMessage());
            exception.printStackTrace();
            startTasks();
            return false;
        }

        JdbcStorageService oldStorageService = storageService;
        settings = newSettings;
        storageService = newStorageService;
        activityTracker.updateSettings(settings);
        activityTracker.updateStorageService(storageService);
        closeStorageService(oldStorageService);
        startTasks();
        return true;
    }

    public TrailSenseSettings settings() {
        return settings;
    }

    public JdbcStorageService storageService() {
        return storageService;
    }

    private void registerCommand() {
        PluginCommand command = getCommand("trailsense");
        if (command == null) {
            getLogger().warning("Command 'trailsense' is missing from plugin.yml.");
            return;
        }

        TrailSenseCommand trailSenseCommand = new TrailSenseCommand(this, activityTracker);
        command.setExecutor(trailSenseCommand);
        command.setTabCompleter(trailSenseCommand);
    }

    private JdbcStorageService createStorageService(TrailSenseSettings settings) throws SQLException {
        JdbcStorageService service = new JdbcStorageService(this, settings.storageSettings());
        service.initialize();
        new StorageMigrationService(this).migrateIfNeeded(settings.storageSettings(), service);
        service.markActive(settings.storageSettings().type());
        getLogger().info("TrailSense storage initialized using " + settings.storageSettings().displayName() + ".");
        return service;
    }

    private void closeStorageService(JdbcStorageService service) {
        if (service == null) {
            return;
        }

        try {
            service.close();
        } catch (SQLException exception) {
            getLogger().warning("Failed to close TrailSense storage: " + exception.getMessage());
        }
    }

    private void startTasks() {
        long dwellTicks = settings.dwellIntervalSeconds() * 20L;
        if (settings.isActivityEnabled(crosis47.minecraft.trailsense.model.ActivityType.DWELL)) {
            dwellTask = getServer().getScheduler().runTaskTimer(
                    this,
                    () -> activityTracker.sampleDwell(),
                    dwellTicks,
                    dwellTicks
            );
        }

        long flushTicks = settings.flushIntervalSeconds() * 20L;
        flushTask = getServer().getScheduler().runTaskTimerAsynchronously(
                this,
                () -> activityTracker.flushBuffered(),
                flushTicks,
                flushTicks
        );
    }

    private void stopTasks() {
        if (dwellTask != null) {
            dwellTask.cancel();
            dwellTask = null;
        }
        if (flushTask != null) {
            flushTask.cancel();
            flushTask = null;
        }
    }
}
