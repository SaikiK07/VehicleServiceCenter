package com.vsc;

import java.io.IOException;
import java.io.InputStream;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.Properties;

/**
 * The one place that opens a JDBC connection to MySQL.
 *
 * Settings come from src/main/resources/application.properties.
 * Nothing connects at startup; connect() is called only when an API request
 * actually needs the database.
 */
public final class Database {

    private static Properties settings;

    private Database() {
    }

    /** Opens a new connection. Always use inside try-with-resources. */
    public static Connection getConnection() throws SQLException {
        Properties config = settings();
        if (config == null) {
            throw new SQLException(
                    "No database settings found. Copy src/main/resources/application.properties.example "
                            + "to application.properties and fill in your MySQL values.");
        }

        String url = config.getProperty("db.url", "").trim();
        String username = config.getProperty("db.username", "").trim();
        String password = config.getProperty("db.password", "").trim();

        if (url.isEmpty() || username.isEmpty()) {
            throw new SQLException("db.url and db.username must be set in application.properties.");
        }

        try {
            Class.forName("com.mysql.cj.jdbc.Driver");
        } catch (ClassNotFoundException e) {
            throw new SQLException("MySQL JDBC driver not found. Check pom.xml.", e);
        }

        try {
            return DriverManager.getConnection(url, username, password);
        } catch (SQLException e) {
            throw new SQLException(
                    "Could not connect to MySQL at " + target(url)
                            + ". Check that the MySQL service is running and that db.username / db.password are correct.",
                    e);
        }
    }

    /** Short label shown by /api/health, e.g. localhost:3306/vehicle_service_center. */
    public static String describeTarget() {
        Properties config = settings();
        return config == null ? "not configured" : target(config.getProperty("db.url", "").trim());
    }

    /** Reads application.properties once and caches it. -Ddb.url=... overrides the file. */
    private static synchronized Properties settings() {
        if (settings != null) {
            return settings;
        }
        Properties config = new Properties();
        try (InputStream in = Database.class.getResourceAsStream("/application.properties")) {
            if (in == null) {
                return null;
            }
            config.load(in);
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read /application.properties", e);
        }
        for (String key : new String[]{"db.url", "db.username", "db.password"}) {
            String override = System.getProperty(key);
            if (override != null && !override.isBlank()) {
                config.setProperty(key, override);
            }
        }
        settings = config;
        return settings;
    }

    /** Hides the password and query parameters before a URL is shown. */
    private static String target(String url) {
        String clean = url == null ? "" : url;
        int question = clean.indexOf('?');
        if (question >= 0) {
            clean = clean.substring(0, question);
        }
        int start = clean.indexOf("jdbc:mysql://");
        return start >= 0 ? clean.substring(start + "jdbc:mysql://".length()) : clean;
    }
}
