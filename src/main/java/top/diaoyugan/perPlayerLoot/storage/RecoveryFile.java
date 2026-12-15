package top.diaoyugan.perPlayerLoot.storage;

import com.google.gson.Gson;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import top.diaoyugan.perPlayerLoot.storage.LootStorage.StoredPersonalDrop;

/** Holds writes that could not reach the live database during a normal shutdown. */
final class RecoveryFile {
    private static final Gson GSON = new Gson();
    private final Path file;

    RecoveryFile(final Path file) {
        this.file = file;
    }

    Snapshot read(final String password) throws IOException, SQLException {
        if (!Files.exists(this.file)) return null;
        try (var connections = new SqliteConnections();
             var connection = connections.open(this.file, password);
             var statement = connection.createStatement();
             var rows = statement.executeQuery("SELECT contents FROM recovery_snapshot WHERE id = 1")) {
            if (!rows.next()) throw new SQLException("The recovery file does not contain a snapshot.");
            Snapshot snapshot = GSON.fromJson(rows.getString(1), Snapshot.class);
            if (snapshot == null || snapshot.inventories() == null || snapshot.drops() == null) {
                throw new SQLException("The recovery snapshot is incomplete.");
            }
            return snapshot;
        }
    }

    void write(final String password, final Snapshot snapshot) throws IOException, SQLException {
        if (snapshot.inventories().isEmpty() && snapshot.drops().isEmpty()) return;
        if (Files.exists(this.file)) throw new IOException("A recovery file already exists at " + this.file);
        Path temporary = Files.createTempFile(this.file.toAbsolutePath().getParent(), "loot-recovery-", ".partial");
        try {
            try (var connections = new SqliteConnections();
                 var connection = connections.open(temporary, password)) {
                try (var statement = connection.createStatement()) {
                    statement.execute("""
                        CREATE TABLE recovery_snapshot (
                            id INTEGER PRIMARY KEY CHECK (id = 1),
                            contents TEXT NOT NULL
                        )
                        """);
                }
                try (var insert = connection.prepareStatement("INSERT INTO recovery_snapshot VALUES (1, ?)")) {
                    insert.setString(1, GSON.toJson(snapshot));
                    insert.executeUpdate();
                }
            }
            Files.move(temporary, this.file, StandardCopyOption.ATOMIC_MOVE);
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    void remove() throws IOException {
        Files.delete(this.file);
    }

    Path path() {
        return this.file;
    }

    record Snapshot(Map<UUID, Map<String, byte[]>> inventories, List<StoredPersonalDrop> drops) {
    }
}
