package com.apextrust.bank.database;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.sql.*;
import java.util.*;

/**
 * Enterprise Database Connection Manager.
 * Handles JDBC connection pooling/lifecycle, automatic schema migrations,
 * and data seeding for H2, SQLite, and MySQL databases.
 */
public class DatabaseConnection {
    private static DatabaseConnection instance;
    private Connection connection;
    private boolean initialized = false;
    private String activeUrl;
    private String activeDriver;

    private DatabaseConnection() {
        initConnection();
    }

    public static synchronized DatabaseConnection getInstance() {
        if (instance == null) {
            instance = new DatabaseConnection();
        }
        return instance;
    }

    private void initConnection() {
        try {
            // Ensure data directory exists for file-based databases
            File dataDir = new File("./data");
            if (!dataDir.exists()) {
                dataDir.mkdirs();
            }

            activeDriver = DatabaseConfig.getDriver();
            activeUrl = DatabaseConfig.getUrl();
            String user = DatabaseConfig.getUsername();
            String pass = DatabaseConfig.getPassword();

            try {
                Class.forName(activeDriver);
            } catch (ClassNotFoundException e) {
                System.err.println("[WARN] Driver class not found: " + activeDriver + ". Trying standard DriverManager resolution.");
            }

            try {
                connection = DriverManager.getConnection(activeUrl, user, pass);
                System.out.println("[DB] Connected successfully to: " + activeUrl);
            } catch (SQLException e) {
                // If embedded file connection fails (e.g. locks), fallback to in-memory H2
                System.err.println("[WARN] Primary database connection failed (" + e.getMessage() + "). Falling back to in-memory H2...");
                activeDriver = "org.h2.Driver";
                activeUrl = "jdbc:h2:mem:apextrust_fallback;DB_CLOSE_DELAY=-1;MODE=MySQL";
                Class.forName(activeDriver);
                connection = DriverManager.getConnection(activeUrl, "sa", "");
                System.out.println("[DB] Connected to in-memory fallback database.");
            }

            if (DatabaseConfig.isAutoInit() && !initialized) {
                runSqlScript("schema.sql");
                if (isTableEmpty("users")) {
                    System.out.println("[DB] Seeding initial data from data.sql...");
                    runSqlScript("data.sql");
                }
                initialized = true;
            }

        } catch (Exception e) {
            System.err.println("[ERROR] DatabaseConnection initialization failed: " + e.getMessage());
            e.printStackTrace();
        }
    }

    public synchronized Connection getConnection() {
        try {
            if (connection == null || connection.isClosed()) {
                initConnection();
            }
        } catch (SQLException e) {
            initConnection();
        }
        return connection;
    }

    /**
     * Executes a SQL script file from the classpath or filesystem.
     */
    public boolean runSqlScript(String scriptName) {
        InputStream in = getClass().getClassLoader().getResourceAsStream(scriptName);
        if (in == null) {
            File f = new File(scriptName);
            if (!f.exists()) {
                f = new File("src/main/resources/" + scriptName);
            }
            if (f.exists()) {
                try {
                    in = new java.io.FileInputStream(f);
                } catch (Exception ignored) {}
            }
        }

        if (in == null) {
            System.err.println("[WARN] SQL script not found: " + scriptName);
            return false;
        }

        try (BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
             Statement stmt = getConnection().createStatement()) {

            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = reader.readLine()) != null) {
                line = line.trim();
                if (line.startsWith("--") || line.startsWith("//") || line.isEmpty()) {
                    continue;
                }
                sb.append(line).append(" ");
                if (line.endsWith(";")) {
                    String sql = sb.toString().replace(";", "").trim();
                    if (!sql.isEmpty()) {
                        try {
                            stmt.execute(sql);
                        } catch (SQLException ex) {
                            // Ignore 'table already exists' or minor DDL warnings
                            if (!ex.getMessage().toLowerCase().contains("already exists")) {
                                System.err.println("[DB SQL Warning] " + ex.getMessage());
                            }
                        }
                    }
                    sb.setLength(0);
                }
            }
            System.out.println("[DB] Successfully executed SQL script: " + scriptName);
            return true;
        } catch (Exception e) {
            System.err.println("[ERROR] Failed to run SQL script " + scriptName + ": " + e.getMessage());
            return false;
        }
    }

    private boolean isTableEmpty(String tableName) {
        try (Statement stmt = getConnection().createStatement();
             ResultSet rs = stmt.executeQuery("SELECT COUNT(*) FROM " + tableName)) {
            if (rs.next()) {
                return rs.getInt(1) == 0;
            }
        } catch (SQLException e) {
            return true;
        }
        return true;
    }

    /**
     * Returns a diagnostic report on database connectivity, active engine, and table counts.
     */
    public Map<String, Object> getHealthStatus() {
        Map<String, Object> status = new LinkedHashMap<>();
        try {
            Connection conn = getConnection();
            DatabaseMetaData meta = conn.getMetaData();
            status.put("connected", !conn.isClosed());
            status.put("databaseProductName", meta.getDatabaseProductName());
            status.put("databaseProductVersion", meta.getDatabaseProductVersion());
            status.put("driverName", meta.getDriverName());
            status.put("driverVersion", meta.getDriverVersion());
            status.put("url", activeUrl);

            Map<String, Integer> tableCounts = new LinkedHashMap<>();
            String[] tables = {"users", "accounts", "transactions", "loan_applications", "system_settings"};
            for (String t : tables) {
                try (Statement s = conn.createStatement();
                     ResultSet rs = s.executeQuery("SELECT COUNT(*) FROM " + t)) {
                    if (rs.next()) {
                        tableCounts.put(t, rs.getInt(1));
                    }
                } catch (Exception e) {
                    tableCounts.put(t, -1);
                }
            }
            status.put("tables", tableCounts);
            status.put("status", "HEALTHY");
        } catch (Exception e) {
            status.put("connected", false);
            status.put("error", e.getMessage());
            status.put("status", "DEGRADED");
        }
        return status;
    }

    public void close() {
        try {
            if (connection != null && !connection.isClosed()) {
                connection.close();
                System.out.println("[DB] Connection closed gracefully.");
            }
        } catch (SQLException e) {
            System.err.println("[ERROR] Error closing database connection: " + e.getMessage());
        }
    }
}
