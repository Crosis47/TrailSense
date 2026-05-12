package crosis47.minecraft.trailsense.config;

import java.util.Locale;

public enum StorageType {
    SQLITE,
    MYSQL;

    public static StorageType from(String value) {
        if (value == null || value.isBlank()) {
            return SQLITE;
        }

        try {
            return StorageType.valueOf(value.trim().toUpperCase(Locale.ROOT).replace('-', '_'));
        } catch (IllegalArgumentException exception) {
            return SQLITE;
        }
    }

    public boolean isMysqlCompatible() {
        return this == MYSQL;
    }
}
