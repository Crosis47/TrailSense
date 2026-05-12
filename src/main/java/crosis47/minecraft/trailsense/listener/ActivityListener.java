package crosis47.minecraft.trailsense.listener;

import crosis47.minecraft.trailsense.model.ActivityType;
import crosis47.minecraft.trailsense.tracking.ActivityTracker;
import java.util.Set;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;

public final class ActivityListener implements Listener {
    private static final Set<String> CONTAINER_INVENTORY_TYPES = Set.of(
            "BARREL",
            "BLAST_FURNACE",
            "BREWING",
            "CHEST",
            "DISPENSER",
            "DROPPER",
            "ENDER_CHEST",
            "FURNACE",
            "HOPPER",
            "SHULKER_BOX",
            "SMOKER"
    );

    private final ActivityTracker tracker;

    public ActivityListener(ActivityTracker tracker) {
        this.tracker = tracker;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerJoin(PlayerJoinEvent event) {
        tracker.rememberCurrentCell(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerQuit(PlayerQuitEvent event) {
        tracker.forgetPlayer(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerChangedWorld(PlayerChangedWorldEvent event) {
        tracker.rememberCurrentCell(event.getPlayer());
    }

    @EventHandler(ignoreCancelled = true, priority = EventPriority.MONITOR)
    public void onPlayerMove(PlayerMoveEvent event) {
        Location to = event.getTo();
        if (to == null) {
            return;
        }

        tracker.recordTravel(event.getPlayer(), to);
    }

    @EventHandler(ignoreCancelled = true, priority = EventPriority.MONITOR)
    public void onBlockPlace(BlockPlaceEvent event) {
        tracker.recordActivity(event.getPlayer(), event.getBlockPlaced().getLocation(), ActivityType.BUILD);
    }

    @EventHandler(ignoreCancelled = true, priority = EventPriority.MONITOR)
    public void onBlockBreak(BlockBreakEvent event) {
        Block block = event.getBlock();
        ActivityType activityType = isMiningBlock(block) ? ActivityType.MINE : ActivityType.BUILD;
        tracker.recordActivity(event.getPlayer(), block.getLocation(), activityType);
    }

    @EventHandler(ignoreCancelled = true, priority = EventPriority.MONITOR)
    public void onInventoryOpen(InventoryOpenEvent event) {
        if (!(event.getPlayer() instanceof Player player)) {
            return;
        }

        InventoryType inventoryType = event.getInventory().getType();
        if (!CONTAINER_INVENTORY_TYPES.contains(inventoryType.name())) {
            return;
        }

        Location location = event.getInventory().getLocation();
        tracker.recordActivity(player, location == null ? player.getLocation() : location, ActivityType.CONTAINER);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerDeath(PlayerDeathEvent event) {
        tracker.recordActivity(event.getEntity(), event.getEntity().getLocation(), ActivityType.DEATH);
    }

    private boolean isMiningBlock(Block block) {
        Material material = block.getType();
        if (isOreMaterial(material)) {
            return true;
        }

        return block.getY() < block.getWorld().getSeaLevel() && isNaturalMineMaterial(material);
    }

    private boolean isOreMaterial(Material material) {
        String name = material.name();
        return name.endsWith("_ORE") || name.equals("ANCIENT_DEBRIS");
    }

    private boolean isNaturalMineMaterial(Material material) {
        String name = material.name();
        return name.equals("STONE")
                || name.equals("DEEPSLATE")
                || name.equals("TUFF")
                || name.equals("GRANITE")
                || name.equals("DIORITE")
                || name.equals("ANDESITE")
                || name.equals("CALCITE")
                || name.equals("DRIPSTONE_BLOCK")
                || name.equals("NETHERRACK")
                || name.equals("BASALT")
                || name.equals("BLACKSTONE")
                || name.equals("END_STONE");
    }
}
