package crosis47.minecraft.trailsense.tracking;

import crosis47.minecraft.trailsense.model.ActivityType;
import crosis47.minecraft.trailsense.model.GridCell;
import crosis47.minecraft.trailsense.storage.CellActivityAccumulator;
import crosis47.minecraft.trailsense.storage.DailyActivityAccumulator;
import crosis47.minecraft.trailsense.storage.PlayerActivityAccumulator;
import crosis47.minecraft.trailsense.storage.StorageBatch;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.bukkit.entity.Player;

public final class ActivityBuffer {
    private final Object lock = new Object();
    private final Map<CellKey, CellActivityAccumulator> cells = new HashMap<>();
    private final Map<PlayerCellKey, PlayerActivityAccumulator> players = new HashMap<>();
    private final Map<DailyCellKey, DailyActivityAccumulator> days = new HashMap<>();

    public void record(
            Player player,
            GridCell cell,
            ActivityType activityType,
            long score,
            long timestamp,
            boolean trackPlayerBreakdown
    ) {
        if (score <= 0) {
            return;
        }

        synchronized (lock) {
            CellKey cellKey = new CellKey(cell.world(), cell.cellX(), cell.cellZ());
            cells.computeIfAbsent(cellKey, ignored -> new CellActivityAccumulator(cell))
                    .add(activityType, score, timestamp);

            String activityDate = LocalDate.ofInstant(Instant.ofEpochMilli(timestamp), ZoneOffset.UTC).toString();
            DailyCellKey dailyCellKey = new DailyCellKey(activityDate, cell.world(), cell.cellX(), cell.cellZ());
            days.computeIfAbsent(dailyCellKey, ignored -> new DailyActivityAccumulator(activityDate, cell))
                    .add(score);

            if (trackPlayerBreakdown) {
                UUID playerId = player.getUniqueId();
                PlayerCellKey playerCellKey = new PlayerCellKey(
                        playerId.toString(),
                        cell.world(),
                        cell.cellX(),
                        cell.cellZ()
                );
                players.computeIfAbsent(
                                playerCellKey,
                                ignored -> new PlayerActivityAccumulator(playerId.toString(), player.getName(), cell)
                        )
                        .add(player.getName(), score, timestamp);
            }
        }
    }

    public StorageBatch drain() {
        synchronized (lock) {
            StorageBatch batch = new StorageBatch(
                    new ArrayList<>(cells.values()),
                    new ArrayList<>(players.values()),
                    new ArrayList<>(days.values())
            );
            cells.clear();
            players.clear();
            days.clear();
            return batch;
        }
    }

    private record CellKey(String world, int cellX, int cellZ) {
    }

    private record PlayerCellKey(String playerUuid, String world, int cellX, int cellZ) {
    }

    private record DailyCellKey(String activityDate, String world, int cellX, int cellZ) {
    }
}
