package top.diaoyugan.perPlayerLoot.storage;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Logger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SqliteEncryptionTest {
    private static final String PASSWORD = "don't lose 杩欐妸閽ュ寵";
    @TempDir Path directory;

    @Test
    void requiresTheOriginalPasswordAfterRestart() throws Exception {
        try (var database = database()) {
            database.open(PASSWORD);
            database.execute(connection -> {
                try (var statement = connection.createStatement()) {
                    statement.execute("CREATE TABLE claims(player TEXT)");
                    statement.execute("INSERT INTO claims VALUES ('player-a')");
                }
                return null;
            });
        }

        assertProtected();
    }

    @Test
    void encryptsLegacyPlaintextDatabaseWithoutLosingClaims() throws Exception {
        try (var connection = DriverManager.getConnection("jdbc:sqlite:" + file());
             var statement = connection.createStatement()) {
            statement.execute("PRAGMA key = 'ignored-by-xerial'");
            statement.execute("PRAGMA journal_mode=WAL");
            statement.execute("CREATE TABLE claims(player TEXT)");
            statement.execute("INSERT INTO claims VALUES ('player-a')");
        }

        try (var database = database()) {
            database.open("");
            assertClaim(database);
        }
        try (var database = database()) {
            database.open(PASSWORD);
            assertClaim(database);
        }
        try (var files = Files.list(this.directory)) {
            assertTrue(files.noneMatch(path -> path.getFileName().toString().contains(".pre-rekey-")));
        }
        assertProtected();
    }

    @Test
    void exportsCommittedWalDataToAStandalonePlaintextFileWhileTheEncryptedSourceIsOpen() throws Exception {
        try (var database = database()) {
            database.open(PASSWORD);
            database.execute(connection -> {
                try (var statement = connection.createStatement()) {
                    statement.execute("CREATE TABLE claims(player TEXT)");
                    statement.execute("INSERT INTO claims VALUES ('player-a')");
                }
                return null;
            });
            Path export = database.exportPlaintext().join();
            assertTrue(Files.exists(file().resolveSibling(file().getFileName() + "-wal")));
            try (var plain = DriverManager.getConnection("jdbc:sqlite:" + export);
                 var statement = plain.createStatement();
                 var rows = statement.executeQuery("SELECT player FROM claims")) {
                assertTrue(rows.next());
                assertEquals("player-a", rows.getString(1));
            }
            assertClaim(database);
        }
        assertProtected();
    }

    @Test
    void emergencySnapshotUsesTheLiveDatabasePassword() throws Exception {
        var file = new RecoveryFile(this.directory.resolve("loot-recovery.sqlite"));
        UUID player = UUID.randomUUID();
        file.write(PASSWORD, new RecoveryFile.Snapshot(Map.of(player, Map.of("chest", new byte[] {42})), List.of()));
        assertThrows(SQLException.class, () -> file.read(""));
        assertThrows(SQLException.class, () -> file.read("wrong"));
        assertArrayEquals(new byte[] {42}, file.read(PASSWORD).inventories().get(player).get("chest"));
    }

    private void assertProtected() throws Exception {
        byte[] encrypted = Files.readAllBytes(file());
        assertThrows(SQLException.class, () -> {
            try (var connection = DriverManager.getConnection("jdbc:sqlite:" + file());
                 var statement = connection.createStatement()) {
                statement.executeQuery("SELECT * FROM claims");
            }
        });
        for (String invalid : new String[] {"", "wrong"}) {
            try (var database = database()) {
                assertThrows(SQLException.class, () -> database.open(invalid));
            }
            assertArrayEquals(encrypted, Files.readAllBytes(file()));
        }
        try (var database = database()) {
            database.open(PASSWORD);
            assertClaim(database);
        }
    }

    private static void assertClaim(SqliteDatabase database) {
        database.execute(connection -> {
            try (var statement = connection.createStatement();
                 var rows = statement.executeQuery("SELECT player FROM claims")) {
                assertTrue(rows.next());
                assertEquals("player-a", rows.getString(1));
            }
            return null;
        });
    }

    private Path file() {
        return this.directory.resolve("loot-data.sqlite");
    }

    private SqliteDatabase database() {
        return new SqliteDatabase(file().toFile(), Logger.getAnonymousLogger());
    }
}
