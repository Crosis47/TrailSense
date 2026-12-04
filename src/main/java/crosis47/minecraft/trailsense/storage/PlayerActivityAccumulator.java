package crosis47.minecraft.trailsense.storage;

import crosis47.minecraft.trailsense.model.GridCell;

public final class PlayerActivityAccumulator {
    private final String playerUuid;
    private String playerName;
    private final String world;
    private final int cellX;
    private final int cellZ;
    private long scoreTotal;
    private long lastSeen;

    public PlayerActivityAccumulator(String playerUuid, String playerName, GridCell cell) {
        this.playerUuid = playerUuid;
        this.playerName = playerName;
        this.world = cell.world();
        this.cellX = cell.cellX();
        this.cellZ = cell.cellZ();
    }

    public void add(String playerName, long score, long timestamp) {
        this.playerName = playerName;
        this.scoreTotal += score;
        this.lastSeen = Math.max(lastSeen, timestamp);
    }

    public void mergeFrom(PlayerActivityAccumulator other) {
        if (other.scoreTotal() <= 0) {
            return;
        }

        if (other.lastSeen() >= lastSeen) {
            playerName = other.playerName();
        }
        scoreTotal += other.scoreTotal();
        lastSeen = Math.max(lastSeen, other.lastSeen());
    }

    public String playerUuid() {
        return playerUuid;
    }

    public String playerName() {
        return playerName;
    }

    public String world() {
        return world;
    }

    public int cellX() {
        return cellX;
    }

    public int cellZ() {
        return cellZ;
    }

    public long scoreTotal() {
        return scoreTotal;
    }

    public long lastSeen() {
        return lastSeen;
    }
}
