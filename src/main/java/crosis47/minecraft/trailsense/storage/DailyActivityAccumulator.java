package crosis47.minecraft.trailsense.storage;

import crosis47.minecraft.trailsense.model.GridCell;

public final class DailyActivityAccumulator {
    private final String activityDate;
    private final String world;
    private final int cellX;
    private final int cellZ;
    private long scoreTotal;

    public DailyActivityAccumulator(String activityDate, GridCell cell) {
        this.activityDate = activityDate;
        this.world = cell.world();
        this.cellX = cell.cellX();
        this.cellZ = cell.cellZ();
    }

    public void add(long score) {
        scoreTotal += score;
    }

    public void mergeFrom(DailyActivityAccumulator other) {
        scoreTotal += other.scoreTotal();
    }

    public String activityDate() {
        return activityDate;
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
}
