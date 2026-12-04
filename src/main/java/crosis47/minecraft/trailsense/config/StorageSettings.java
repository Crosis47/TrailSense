package crosis47.minecraft.trailsense.config;

import java.nio.file.Path;
import java.util.Objects;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

public record StorageSettings(
        StorageType type,
        int flushIntervalSeconds,
        String sqliteFile,
        String host,
        int port,
        String database,
        String username,
        String password,
        String parameters,
        String tablePrefix,
        boolean createDatabase
) {
    public static StorageSettings from(JavaPlugin plugin) {
        StorageType type = StorageType.from(plugin.getConfig().getString("storage.type", "sqlite"));
        return from(plugin, type);
    }

    public static StorageSettings from(JavaPlugin plugin, StorageType type) {
        FileConfiguration config = plugin.getConfig();
        String remotePath = "storage." + type.name().toLowerCase();

        return new StorageSettings(
                type,
                Math.max(5, config.getInt("storage.flush-interval-seconds", 60)),
                config.getString("storage.sqlite.file", "trailsense.db"),
                config.getString(remotePath + ".host", "localhost"),
                config.getInt(remotePath + ".port", 3306),
                config.getString(remotePath + ".database", "trailsense"),
                config.getString(remotePath + ".username", "trailsense"),
                config.getString(remotePath + ".password", ""),
                config.getString(remotePath + ".parameters", defaultParameters(type)),
                type.isMysqlCompatible() ? config.getString(remotePath + ".table-prefix", "") : "",
                type.isMysqlCompatible() && config.getBoolean(remotePath + ".create-database", true)
        );
    }

    public StorageSettings withoutDatabaseCreation() {
        return new StorageSettings(
                type,
                flushIntervalSeconds,
                sqliteFile,
                host,
                port,
                database,
                username,
                password,
                parameters,
                tablePrefix,
                false
        );
    }

    public String driverClassName() {
        return switch (type) {
            case SQLITE -> "org.sqlite.JDBC";
            case MYSQL -> "com.mysql.cj.jdbc.Driver";
        };
    }

    public String jdbcUrl(JavaPlugin plugin) {
        return switch (type) {
            case SQLITE -> sqliteUrl(plugin);
            case MYSQL -> remoteUrl("mysql");
        };
    }

    public String serverJdbcUrl() {
        if (!type.isMysqlCompatible()) {
            throw new IllegalStateException("Only MySQL-compatible storage has a server JDBC URL");
        }
        return remoteServerUrl("mysql");
    }

    public String displayName() {
        return switch (type) {
            case SQLITE -> "SQLite";
            case MYSQL -> "MySQL";
        };
    }

    public boolean usesCredentials() {
        return type.isMysqlCompatible();
    }

    private String sqliteUrl(JavaPlugin plugin) {
        return "jdbc:sqlite:" + sqlitePath(plugin).toAbsolutePath();
    }

    public Path sqlitePath(JavaPlugin plugin) {
        return plugin.getDataFolder().toPath().resolve(sqliteFile).normalize();
    }

    public boolean hasNonDefaultMysqlConnectionSettings() {
        return type == StorageType.MYSQL
                && (!Objects.equals(host, "localhost")
                || port != 3306
                || !Objects.equals(database, "trailsense")
                || !Objects.equals(username, "trailsense")
                || (password != null && !password.isBlank()));
    }

    private String remoteUrl(String protocol) {
        String baseUrl = "jdbc:" + protocol + "://" + host + ":" + port + "/" + database;
        if (parameters == null || parameters.isBlank()) {
            return baseUrl;
        }
        return baseUrl + "?" + parameters;
    }

    private String remoteServerUrl(String protocol) {
        String baseUrl = "jdbc:" + protocol + "://" + host + ":" + port + "/";
        if (parameters == null || parameters.isBlank()) {
            return baseUrl;
        }
        return baseUrl + "?" + parameters;
    }

    private static String defaultParameters(StorageType type) {
        return switch (type) {
            case MYSQL -> "useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC";
            case SQLITE -> "";
        };
    }
}
