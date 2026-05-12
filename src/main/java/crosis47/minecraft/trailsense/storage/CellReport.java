package crosis47.minecraft.trailsense.storage;

import crosis47.minecraft.trailsense.model.ActivityType;
import java.util.EnumMap;
import java.util.Map;
import java.util.Optional;

public record CellReport(
        String world,
        int cellX,
        int cellZ,
        long scoreTotal,
        EnumMap<ActivityType, Long> activityScores,
        long firstSeen,
        long lastSeen
) {
    public long score(ActivityType activityType) {
        return activityScores.getOrDefault(activityType, 0L);
    }

    public Optional<ActivityType> dominantActivity() {
        return activityScores.entrySet().stream()
                .filter(entry -> entry.getValue() > 0)
                .max(Map.Entry.comparingByValue())
                .map(Map.Entry::getKey);
    }
}
