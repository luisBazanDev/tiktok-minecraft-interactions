package dev.luisb.tiktokminecraftinteractions.data;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

public final class WhitelistRepository implements AutoCloseable {
    private final Connection connection;

    public WhitelistRepository(Path databasePath) throws IOException, SQLException {
        Files.createDirectories(databasePath.getParent());
        try {
            Class.forName("org.sqlite.JDBC");
        } catch (ClassNotFoundException exception) {
            throw new SQLException("SQLite JDBC driver is missing from the plugin JAR.", exception);
        }
        this.connection = DriverManager.getConnection("jdbc:sqlite:" + databasePath);
        try (Statement statement = connection.createStatement()) {
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS registrations (
                        tiktok_username TEXT PRIMARY KEY COLLATE NOCASE,
                        minecraft_username TEXT NOT NULL UNIQUE COLLATE NOCASE,
                        created_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,
                        updated_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP
                    )
                    """);
        }
    }

    public synchronized Registration register(String tiktokUsername, String minecraftUsername)
            throws SQLException {
        connection.setAutoCommit(false);
        try {
            String previous = findMinecraftUsername(tiktokUsername);
            String currentOwner = findTikTokUsernameByMinecraftName(minecraftUsername);
            if (currentOwner != null && !currentOwner.equalsIgnoreCase(tiktokUsername)) {
                connection.rollback();
                return new Registration(false, null, true);
            }

            if (previous == null) {
                try (PreparedStatement statement = connection.prepareStatement(
                        "INSERT INTO registrations (tiktok_username, minecraft_username) VALUES (?, ?)"
                )) {
                    statement.setString(1, tiktokUsername);
                    statement.setString(2, minecraftUsername);
                    statement.executeUpdate();
                }
                connection.commit();
                return new Registration(true, null, false);
            }

            if (previous.equalsIgnoreCase(minecraftUsername)) {
                connection.commit();
                return new Registration(false, previous, false);
            }

            try (PreparedStatement statement = connection.prepareStatement("""
                    UPDATE registrations
                    SET minecraft_username = ?, updated_at = CURRENT_TIMESTAMP
                    WHERE tiktok_username = ?
                    """)) {
                statement.setString(1, minecraftUsername);
                statement.setString(2, tiktokUsername);
                statement.executeUpdate();
            }
            connection.commit();
            return new Registration(false, previous, false);
        } catch (SQLException exception) {
            connection.rollback();
            throw exception;
        } finally {
            connection.setAutoCommit(true);
        }
    }

    public synchronized List<String> getMinecraftUsernames() throws SQLException {
        List<String> usernames = new ArrayList<>();
        try (Statement statement = connection.createStatement();
             ResultSet results = statement.executeQuery(
                     "SELECT minecraft_username FROM registrations ORDER BY minecraft_username"
             )) {
            while (results.next()) usernames.add(results.getString(1));
        }
        return usernames;
    }

    public synchronized void restore(String tiktokUsername, Registration previousState) throws SQLException {
        connection.setAutoCommit(false);
        try {
            if (previousState.created()) {
                try (PreparedStatement statement = connection.prepareStatement(
                        "DELETE FROM registrations WHERE tiktok_username = ?"
                )) {
                    statement.setString(1, tiktokUsername);
                    statement.executeUpdate();
                }
            } else if (previousState.previousMinecraftUsername() != null) {
                try (PreparedStatement statement = connection.prepareStatement("""
                        UPDATE registrations
                        SET minecraft_username = ?, updated_at = CURRENT_TIMESTAMP
                        WHERE tiktok_username = ?
                        """)) {
                    statement.setString(1, previousState.previousMinecraftUsername());
                    statement.setString(2, tiktokUsername);
                    statement.executeUpdate();
                }
            }
            connection.commit();
        } catch (SQLException exception) {
            connection.rollback();
            throw exception;
        } finally {
            connection.setAutoCommit(true);
        }
    }

    private String findMinecraftUsername(String tiktokUsername) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT minecraft_username FROM registrations WHERE tiktok_username = ?"
        )) {
            statement.setString(1, tiktokUsername);
            try (ResultSet results = statement.executeQuery()) {
                return results.next() ? results.getString(1) : null;
            }
        }
    }

    private String findTikTokUsernameByMinecraftName(String minecraftUsername) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT tiktok_username FROM registrations WHERE minecraft_username = ?"
        )) {
            statement.setString(1, minecraftUsername);
            try (ResultSet results = statement.executeQuery()) {
                return results.next() ? results.getString(1) : null;
            }
        }
    }

    @Override
    public synchronized void close() throws IOException {
        try {
            connection.close();
        } catch (SQLException exception) {
            throw new IOException("Failed to close SQLite connection.", exception);
        }
    }

    public record Registration(boolean created, String previousMinecraftUsername, boolean conflict) {
    }
}
