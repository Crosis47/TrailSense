package crosis47.minecraft.trailsense.util;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

public final class TimeFormatter {
    private static final DateTimeFormatter DATE_TIME_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
            .withZone(ZoneId.systemDefault());

    private TimeFormatter() {
    }

    public static String formatDateTime(long timestamp) {
        if (timestamp <= 0) {
            return "never";
        }
        return DATE_TIME_FORMATTER.format(Instant.ofEpochMilli(timestamp));
    }

    public static String formatAge(long timestamp) {
        if (timestamp <= 0) {
            return "never";
        }

        Duration duration = Duration.between(Instant.ofEpochMilli(timestamp), Instant.now());
        if (duration.isNegative() || duration.getSeconds() < 5) {
            return "just now";
        }

        long days = duration.toDays();
        if (days > 0) {
            return days + "d ago";
        }

        long hours = duration.toHours();
        if (hours > 0) {
            return hours + "h ago";
        }

        long minutes = duration.toMinutes();
        if (minutes > 0) {
            return minutes + "m ago";
        }

        return duration.getSeconds() + "s ago";
    }
}
