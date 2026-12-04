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
import java.util.List;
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

    public void restore(StorageBatch batch) {
        if (batch.isEmpty()) {
            return;
        }

        synchronized (lock) {
            restoreCells(batch.cells());
            restorePlayers(batch.players());
            restoreDays(batch.days());
        }
    }

    private void restoreCells(List<CellActivityAccumulator> restoredCells) {
        for (CellActivityAccumulator cell : restoredCells) {
            CellKey cellKey = new CellKey(cell.world(), cell.cellX(), cell.cellZ());
            CellActivityAccumulator currentCell = cells.get(cellKey);
            if (currentCell == null) {
                cells.put(cellKey, cell);
                continue;
            }
            currentCell.mergeFrom(cell);
        }
    }

    private void restorePlayers(List<PlayerActivityAccumulator> restoredPlayers) {
        for (PlayerActivityAccumulator player : restoredPlayers) {
            PlayerCellKey playerCellKey = new PlayerCellKey(
                    player.playerUuid(),
                    player.world(),
                    player.cellX(),
                    player.cellZ()
            );
            PlayerActivityAccumulator currentPlayer = players.get(playerCellKey);
            if (currentPlayer == null) {
                players.put(playerCellKey, player);
                continue;
            }
            currentPlayer.mergeFrom(player);
        }
    }

    private void restoreDays(List<DailyActivityAccumulator> restoredDays) {
        for (DailyActivityAccumulator day : restoredDays) {
            DailyCellKey dailyCellKey = new DailyCellKey(day.activityDate(), day.world(), day.cellX(), day.cellZ());
            DailyActivityAccumulator currentDay = days.get(dailyCellKey);
            if (currentDay == null) {
                days.put(dailyCellKey, day);
                continue;
            }
            currentDay.mergeFrom(day);
        }
    }

    private record CellKey(String world, int cellX, int cellZ) {
    }

    private record PlayerCellKey(String playerUuid, String world, int cellX, int cellZ) {
    }

    private record DailyCellKey(String activityDate, String world, int cellX, int cellZ) {
    }
}
