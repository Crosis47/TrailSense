package crosis47.minecraft.trailsense.storage;

import java.util.List;

public record StorageSnapshot(
        List<CellReport> cells,
        List<PlayerCellReport> players,
        List<DailyActivityReport> days
) {
    public int totalRows() {
        return cells.size() + players.size() + days.size();
    }
}
