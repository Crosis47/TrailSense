package crosis47.minecraft.trailsense.storage;

import crosis47.minecraft.trailsense.model.ActivityType;
import crosis47.minecraft.trailsense.model.GridCell;
import java.util.EnumMap;

public final class CellActivityAccumulator {
    private final String world;
    private final int cellX;
    private final int cellZ;
    private final EnumMap<ActivityType, Long> activityScores = new EnumMap<>(ActivityType.class);
    private long scoreTotal;
    private long firstSeen = Long.MAX_VALUE;
    private long lastSeen;

    public CellActivityAccumulator(GridCell cell) {
        this.world = cell.world();
        this.cellX = cell.cellX();
        this.cellZ = cell.cellZ();
    }

    public void add(ActivityType activityType, long score, long timestamp) {
        activityScores.merge(activityType, score, Long::sum);
        scoreTotal += score;
        firstSeen = Math.min(firstSeen, timestamp);
        lastSeen = Math.max(lastSeen, timestamp);
    }

    public void mergeFrom(CellActivityAccumulator other) {
        if (other.scoreTotal() <= 0) {
            return;
        }

        for (ActivityType activityType : ActivityType.values()) {
            long score = other.score(activityType);
            if (score > 0) {
                activityScores.merge(activityType, score, Long::sum);
            }
        }
        scoreTotal += other.scoreTotal();
        firstSeen = Math.min(firstSeen, other.firstSeen());
        lastSeen = Math.max(lastSeen, other.lastSeen());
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

    public long score(ActivityType activityType) {
        return activityScores.getOrDefault(activityType, 0L);
    }

    public long scoreTotal() {
        return scoreTotal;
    }

    public long firstSeen() {
        return firstSeen == Long.MAX_VALUE ? lastSeen : firstSeen;
    }

    public long lastSeen() {
        return lastSeen;
    }
}
