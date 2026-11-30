package com.apextrust.bank.database;

import java.io.InputStream;
import java.util.Properties;

/**
 * Loads database configuration from application.properties with robust fallbacks.
 * Supports H2 (embedded file / memory), SQLite, and MySQL.
 */
public class DatabaseConfig {
    private static final Properties props = new Properties();

    static {
        try (InputStream in = DatabaseConfig.class.getClassLoader().getResourceAsStream("application.properties")) {
            if (in != null) {
                props.load(in);
            }
        } catch (Exception e) {
            System.err.println("[WARN] Could not load application.properties, using built-in defaults: " + e.getMessage());
        }
    }

    public static String getDbType() {
        return System.getProperty("db.type", props.getProperty("db.type", "h2")).trim().toLowerCase();
    }

    public static String getDriver() {
        String type = getDbType();
        switch (type) {
            case "mysql":
                return props.getProperty("db.mysql.driver", "com.mysql.cj.jdbc.Driver");
            case "sqlite":
                return props.getProperty("db.sqlite.driver", "org.sqlite.JDBC");
            case "h2":
            default:
                return props.getProperty("db.h2.driver", "org.h2.Driver");
        }
    }

    public static String getUrl() {
        String type = getDbType();
        switch (type) {
            case "mysql":
                return props.getProperty("db.mysql.url", "jdbc:mysql://localhost:3306/apextrust_bank?createDatabaseIfNotExist=true&useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC");
            case "sqlite":
                return props.getProperty("db.sqlite.url", "jdbc:sqlite:./data/apextrust_bank.db");
            case "h2":
            default:
                return props.getProperty("db.h2.url", "jdbc:h2:./data/apextrust_bank;DB_CLOSE_DELAY=-1;AUTO_SERVER=TRUE;MODE=MySQL");
        }
    }

    public static String getUsername() {
        String type = getDbType();
        switch (type) {
            case "mysql":
                return props.getProperty("db.mysql.username", "root");
            case "sqlite":
                return props.getProperty("db.sqlite.username", "");
            case "h2":
            default:
                return props.getProperty("db.h2.username", "sa");
        }
    }

    public static String getPassword() {
        String type = getDbType();
        switch (type) {
            case "mysql":
                return props.getProperty("db.mysql.password", "");
            case "sqlite":
                return props.getProperty("db.sqlite.password", "");
            case "h2":
            default:
                return props.getProperty("db.h2.password", "");
        }
    }

    public static boolean isAutoInit() {
        return Boolean.parseBoolean(props.getProperty("db.auto_init", "true"));
    }

    public static int getServerPort() {
        try {
            return Integer.parseInt(props.getProperty("server.port", "8080"));
        } catch (NumberFormatException e) {
            return 8080;
        }
    }
}
