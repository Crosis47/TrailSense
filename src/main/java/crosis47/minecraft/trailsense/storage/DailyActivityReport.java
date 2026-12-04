package crosis47.minecraft.trailsense.storage;

public record DailyActivityReport(
        String activityDate,
        String world,
        int cellX,
        int cellZ,
        long scoreTotal
) {
}
