package crosis47.minecraft.trailsense.storage;

import java.util.List;

public record StorageBatch(
        List<CellActivityAccumulator> cells,
        List<PlayerActivityAccumulator> players,
        List<DailyActivityAccumulator> days
) {
    public boolean isEmpty() {
        return cells.isEmpty() && players.isEmpty() && days.isEmpty();
    }
}
