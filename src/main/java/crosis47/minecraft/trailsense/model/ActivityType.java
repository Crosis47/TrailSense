package crosis47.minecraft.trailsense.model;

public enum ActivityType {
    TRAVEL("travel", "Travel", "score_travel"),
    DWELL("dwell", "Dwell", "score_dwell"),
    BUILD("build", "Build", "score_build"),
    MINE("mine", "Mine", "score_mine"),
    CONTAINER("container", "Container", "score_container"),
    DEATH("death", "Death", "score_death");

    private final String configKey;
    private final String displayName;
    private final String columnName;

    ActivityType(String configKey, String displayName, String columnName) {
        this.configKey = configKey;
        this.displayName = displayName;
        this.columnName = columnName;
    }

    public String configKey() {
        return configKey;
    }

    public String displayName() {
        return displayName;
    }

    public String columnName() {
        return columnName;
    }
}
