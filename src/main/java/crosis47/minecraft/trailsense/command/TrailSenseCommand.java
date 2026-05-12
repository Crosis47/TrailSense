package crosis47.minecraft.trailsense.command;

import crosis47.minecraft.trailsense.TrailSensePlugin;
import crosis47.minecraft.trailsense.model.ActivityType;
import crosis47.minecraft.trailsense.model.GridCell;
import crosis47.minecraft.trailsense.storage.CellReport;
import crosis47.minecraft.trailsense.storage.JdbcStorageService;
import crosis47.minecraft.trailsense.storage.PlayerCellReport;
import crosis47.minecraft.trailsense.tracking.ActivityTracker;
import crosis47.minecraft.trailsense.util.TimeFormatter;
import java.sql.SQLException;
import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

public final class TrailSenseCommand implements CommandExecutor, TabCompleter {
    private static final int DEFAULT_LIMIT = 10;
    private static final int MAX_LIMIT = 25;

    private final TrailSensePlugin plugin;
    private final ActivityTracker activityTracker;

    public TrailSenseCommand(
            TrailSensePlugin plugin,
            ActivityTracker activityTracker
    ) {
        this.plugin = plugin;
        this.activityTracker = activityTracker;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0 || args[0].equalsIgnoreCase("help")) {
            sendHelp(sender, label);
            return true;
        }

        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "top" -> handleTop(sender, args);
            case "inspect" -> handleInspect(sender);
            case "player" -> handlePlayer(sender, args);
            case "reload" -> handleReload(sender);
            default -> sendHelp(sender, label);
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            return filter(List.of("top", "inspect", "player", "reload", "help"), args[0]);
        }

        if (args.length == 2 && args[0].equalsIgnoreCase("top")) {
            List<String> suggestions = new ArrayList<>();
            suggestions.add("all");
            Bukkit.getWorlds().forEach(world -> suggestions.add(world.getName()));
            suggestions.add("5");
            suggestions.add("10");
            suggestions.add("25");
            return filter(suggestions, args[1]);
        }

        if (args.length == 2 && args[0].equalsIgnoreCase("player")) {
            return filter(Bukkit.getOnlinePlayers().stream().map(Player::getName).toList(), args[1]);
        }

        if (args.length == 3 && (args[0].equalsIgnoreCase("top") || args[0].equalsIgnoreCase("player"))) {
            return filter(List.of("5", "10", "25"), args[2]);
        }

        return List.of();
    }

    private void handleTop(CommandSender sender, String[] args) {
        if (!hasPermission(sender, "trailsense.inspect")) {
            return;
        }

        String world = sender instanceof Player player ? player.getWorld().getName() : null;
        int limit = DEFAULT_LIMIT;

        if (args.length >= 2) {
            if (args[1].equalsIgnoreCase("all")) {
                world = null;
            } else if (isInteger(args[1])) {
                limit = clampLimit(Integer.parseInt(args[1]));
            } else {
                world = args[1];
            }
        }

        if (args.length >= 3) {
            if (!isInteger(args[2])) {
                sender.sendMessage("Limit must be a number.");
                return;
            }
            limit = clampLimit(Integer.parseInt(args[2]));
        }

        String finalWorld = world;
        int finalLimit = limit;
        runStorageTask(sender, "load top areas", () -> {
            activityTracker.flushBuffered();
            JdbcStorageService storageService = plugin.storageService();
            List<CellReport> reports = storageService.findTopCells(finalWorld, finalLimit);
            runSync(() -> sendTopReport(sender, finalWorld, reports));
        });
    }

    private void handleInspect(CommandSender sender) {
        if (!hasPermission(sender, "trailsense.inspect")) {
            return;
        }
        if (!(sender instanceof Player player)) {
            sender.sendMessage("Only players can inspect the current area.");
            return;
        }

        GridCell cell = GridCell.from(player.getLocation(), plugin.settings().gridSizeChunks());
        runStorageTask(sender, "inspect this area", () -> {
            activityTracker.flushBuffered();
            JdbcStorageService storageService = plugin.storageService();
            Optional<CellReport> report = storageService.findCell(cell.world(), cell.cellX(), cell.cellZ());
            runSync(() -> sendInspectReport(sender, cell, report));
        });
    }

    private void handlePlayer(CommandSender sender, String[] args) {
        if (!hasPermission(sender, "trailsense.player")) {
            return;
        }
        if (!plugin.settings().trackPlayerBreakdown()) {
            sender.sendMessage("Player activity breakdown is disabled in config.yml.");
            return;
        }
        if (args.length < 2) {
            sender.sendMessage("Usage: /trailsense player <name> [limit]");
            return;
        }

        int limit = DEFAULT_LIMIT;
        if (args.length >= 3) {
            if (!isInteger(args[2])) {
                sender.sendMessage("Limit must be a number.");
                return;
            }
            limit = clampLimit(Integer.parseInt(args[2]));
        }

        String playerName = args[1];
        int finalLimit = limit;
        runStorageTask(sender, "load player report", () -> {
            activityTracker.flushBuffered();
            JdbcStorageService storageService = plugin.storageService();
            List<PlayerCellReport> reports = storageService.findTopPlayerCells(playerName, finalLimit);
            runSync(() -> sendPlayerReport(sender, playerName, reports));
        });
    }

    private void handleReload(CommandSender sender) {
        if (!hasPermission(sender, "trailsense.reload")) {
            return;
        }

        if (plugin.reloadTrailSense()) {
            sender.sendMessage("TrailSense configuration reloaded.");
            return;
        }

        sender.sendMessage("TrailSense reload failed. Keeping the previous storage connection active.");
    }

    private void sendHelp(CommandSender sender, String label) {
        sender.sendMessage("TrailSense commands:");
        sender.sendMessage("/" + label + " top [world|all] [limit]");
        sender.sendMessage("/" + label + " inspect");
        sender.sendMessage("/" + label + " player <name> [limit]");
        sender.sendMessage("/" + label + " reload");
    }

    private void sendTopReport(CommandSender sender, String world, List<CellReport> reports) {
        sender.sendMessage("Top Active Areas" + (world == null ? "" : " - " + world));
        if (reports.isEmpty()) {
            sender.sendMessage("No TrailSense activity has been recorded yet.");
            return;
        }

        int index = 1;
        for (CellReport report : reports) {
            sender.sendMessage(index + ". " + report.world() + " " + report.cellX() + "," + report.cellZ()
                    + " | Score: " + formatNumber(report.scoreTotal())
                    + " | Last active: " + TimeFormatter.formatAge(report.lastSeen())
                    + " | Main: " + dominantActivity(report));
            index++;
        }
    }

    private void sendInspectReport(CommandSender sender, GridCell cell, Optional<CellReport> report) {
        sender.sendMessage("TrailSense Area Report");
        sender.sendMessage("World: " + cell.world());
        sender.sendMessage("Cell: " + cell.cellX() + "," + cell.cellZ());
        sender.sendMessage("Bounds: x " + cell.minBlockX() + " to " + cell.maxBlockX()
                + ", z " + cell.minBlockZ() + " to " + cell.maxBlockZ());

        if (report.isEmpty()) {
            sender.sendMessage("No activity recorded for this area yet.");
            return;
        }

        CellReport cellReport = report.get();
        sender.sendMessage("Score: " + formatNumber(cellReport.scoreTotal()));
        sender.sendMessage("First seen: " + TimeFormatter.formatDateTime(cellReport.firstSeen()));
        sender.sendMessage("Last active: " + TimeFormatter.formatAge(cellReport.lastSeen()));
        sender.sendMessage("Activity:");
        for (ActivityType activityType : ActivityType.values()) {
            sender.sendMessage("- " + activityType.displayName() + ": "
                    + formatNumber(cellReport.score(activityType)));
        }
    }

    private void sendPlayerReport(CommandSender sender, String requestedName, List<PlayerCellReport> reports) {
        sender.sendMessage("TrailSense Player Report: " + requestedName);
        if (reports.isEmpty()) {
            sender.sendMessage("No activity has been recorded for that player.");
            return;
        }

        int index = 1;
        for (PlayerCellReport report : reports) {
            sender.sendMessage(index + ". " + report.world() + " " + report.cellX() + "," + report.cellZ()
                    + " | Score: " + formatNumber(report.scoreTotal())
                    + " | Last active: " + TimeFormatter.formatAge(report.lastSeen()));
            index++;
        }
    }

    private String dominantActivity(CellReport report) {
        return report.dominantActivity()
                .map(ActivityType::displayName)
                .orElse("None");
    }

    private boolean hasPermission(CommandSender sender, String permission) {
        if (sender.hasPermission("trailsense.admin") || sender.hasPermission(permission)) {
            return true;
        }

        sender.sendMessage("You do not have permission to use that TrailSense command.");
        return false;
    }

    private void runStorageTask(CommandSender sender, String action, SqlTask task) {
        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                task.run();
            } catch (SQLException exception) {
                plugin.getLogger().severe("Failed to " + action + ": " + exception.getMessage());
                runSync(() -> sender.sendMessage("TrailSense failed to " + action + ". Check the server console."));
            }
        });
    }

    private void runSync(Runnable runnable) {
        plugin.getServer().getScheduler().runTask(plugin, runnable);
    }

    private List<String> filter(List<String> values, String prefix) {
        String lowerPrefix = prefix.toLowerCase(Locale.ROOT);
        return values.stream()
                .filter(value -> value.toLowerCase(Locale.ROOT).startsWith(lowerPrefix))
                .toList();
    }

    private boolean isInteger(String value) {
        try {
            Integer.parseInt(value);
            return true;
        } catch (NumberFormatException exception) {
            return false;
        }
    }

    private int clampLimit(int limit) {
        return Math.max(1, Math.min(MAX_LIMIT, limit));
    }

    private String formatNumber(long value) {
        return NumberFormat.getIntegerInstance(Locale.US).format(value);
    }

    @FunctionalInterface
    private interface SqlTask {
        void run() throws SQLException;
    }
}
