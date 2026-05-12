package crosis47.minecraft.trailsense.storage;

public record PlayerCellReport(
        String playerUuid,
        String playerName,
        String world,
        int cellX,
        int cellZ,
        long scoreTotal,
        long lastSeen
) {
}
