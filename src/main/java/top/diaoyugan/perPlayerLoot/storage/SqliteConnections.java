package top.diaoyugan.perPlayerLoot.storage;

import java.io.Closeable;
import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.net.JarURLConnection;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Arrays;
import java.util.Properties;

/** Isolate SQLite3 Multiple Ciphers from Paper's unencrypted driver with the same org.sqlite classes. */
final class SqliteConnections implements Closeable {
    private static final byte[] SQLITE_HEADER = "SQLite format 3\0".getBytes(StandardCharsets.US_ASCII);
    private URLClassLoader loader;

    Connection open(final Path file, final String password) throws SQLException {
        boolean encrypt = password != null && !password.isBlank();
        if (encrypt && password.indexOf('\0') >= 0) {
            throw new SQLException("database.password cannot contain a NUL character.");
        }
        try {
            loadDriver();
            // Only a recognized plaintext database may be rekeyed. Never retry a failed key as plaintext.
            if (encrypt && hasPlaintextHeader(file)) {
                encryptExisting(file, password);
            }
            return connect(file, encrypt ? password : "");
        } catch (IOException | ReflectiveOperationException exception) {
            throw new SQLException("Could not initialize the SQLite encryption driver.", exception);
        }
    }

    private void loadDriver() throws IOException, SQLException {
        if (this.loader != null) return;
        URL resource = getClass().getResource("/META-INF/maven/io.github.willena/sqlite-jdbc/pom.properties");
        if (resource == null || !(resource.openConnection() instanceof JarURLConnection jar)) {
            throw new SQLException("SQLite3 Multiple Ciphers driver not found.");
        }
        this.loader = new URLClassLoader(new URL[] {jar.getJarFileURL()}, ClassLoader.getPlatformClassLoader());
    }

    Path exportPlaintext(final Path source, final String password) throws SQLException, IOException {
        loadDriver();
        Path directory = source.toAbsolutePath().getParent();
        Path temporary = Files.createTempFile(directory, "loot-data-decrypted-", ".partial");
        try {
            try (Connection input = connect(source, password, true)) {
                vacuumInto(input, temporary);
            }
            if (!hasPlaintextHeader(temporary)) {
                try (Connection copy = connect(temporary, password); Statement statement = copy.createStatement()) {
                    requireResult(statement, "PRAGMA journal_mode=DELETE", "delete");
                    requireResult(statement, "PRAGMA rekey = ''", "ok");
                }
            }
            if (!hasPlaintextHeader(temporary)) throw new SQLException("Export is still encrypted.");
            try (Connection plain = connect(temporary, "", true); Statement check = plain.createStatement()) {
                requireResult(check, "PRAGMA integrity_check", "ok");
            }
            String baseName = temporary.getFileName().toString().replaceFirst("\\.partial$", "");
            return Files.move(temporary, directory.resolve(baseName + ".sqlite"));
        } catch (ReflectiveOperationException exception) {
            throw new SQLException("Could not initialize the SQLite export driver.", exception);
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    private static void vacuumInto(final Connection input, final Path output) throws SQLException {
        try (var snapshot = input.prepareStatement("VACUUM INTO ?")) {
            snapshot.setString(1, output.toString());
            snapshot.execute();
        }
    }

    private void encryptExisting(final Path file, final String password)
        throws SQLException, IOException, ReflectiveOperationException {
        Path backup = Files.createTempFile(file.toAbsolutePath().getParent(), file.getFileName() + ".pre-rekey-", ".bak");
        boolean complete = false;
        try {
            try (Connection plain = connect(file, ""); Statement statement = plain.createStatement()) {
                // Checkpoint the WAL and keep other writers out until rekey finishes.
                requireResult(statement, "PRAGMA locking_mode=EXCLUSIVE", "exclusive");
                requireResult(statement, "PRAGMA journal_mode=DELETE", "delete");
                statement.execute("BEGIN EXCLUSIVE");
                statement.execute("COMMIT");
                vacuumInto(plain, backup);
                try (Connection copy = connect(backup, ""); Statement check = copy.createStatement()) {
                    requireResult(check, "PRAGMA integrity_check", "ok");
                }
                complete = true;
                requireResult(statement, "PRAGMA rekey = '" + password.replace("'", "''") + "'", "ok");
            }
            try (Connection verified = connect(file, password); Statement check = verified.createStatement()) {
                if (hasPlaintextHeader(file)) throw new SQLException("Database is still plaintext.");
                requireResult(check, "PRAGMA integrity_check", "ok");
            }
        } catch (SQLException | IOException | ReflectiveOperationException failure) {
            if (complete) {
                throw new SQLException("Encryption failed. Stop the server and preserve the plaintext backup at "
                    + backup + ". See Database encryption recovery in the project README.", failure);
            }
            Files.deleteIfExists(backup);
            throw failure;
        }
        Files.delete(backup);
    }

    private Connection connect(final Path file, final String key) throws ReflectiveOperationException, SQLException {
        return connect(file, key, false);
    }

    private Connection connect(final Path file, final String key, final boolean readOnly)
        throws ReflectiveOperationException, SQLException {
        Properties properties = new Properties();
        if (readOnly) {
            properties.setProperty("open_mode", "1"); // SQLITE_OPEN_READONLY
            properties.setProperty("busy_timeout", "5000");
        }
        properties.setProperty("cipher", "sqlcipher");
        properties.setProperty("key", key);
        // Construct the connection directly to avoid DriverManager selecting or registering a server-wide driver.
        String path = file.toAbsolutePath().toString();
        try {
            return this.loader.loadClass("org.sqlite.jdbc4.JDBC4Connection").asSubclass(Connection.class)
                .getConstructor(String.class, String.class, Properties.class)
                .newInstance("jdbc:sqlite:" + path, path, properties);
        } catch (InvocationTargetException exception) {
            throw new SQLException("Cannot read loot-data.sqlite. Check database.password and file integrity.",
                exception.getCause());
        }
    }

    private static boolean hasPlaintextHeader(final Path file) throws IOException {
        if (!Files.exists(file)) return false;
        try (var input = Files.newInputStream(file)) {
            return Arrays.equals(SQLITE_HEADER, input.readNBytes(SQLITE_HEADER.length));
        }
    }

    private static void requireResult(final Statement statement, final String sql, final String expected)
        throws SQLException {
        try (var result = statement.executeQuery(sql)) {
            if (!result.next() || !expected.equalsIgnoreCase(result.getString(1))) {
                throw new SQLException("SQLite did not return the expected result for " + sql.split("=", 2)[0].strip() + ".");
            }
        }
    }

    @Override
    public void close() throws IOException {
        if (this.loader != null) this.loader.close();
    }
}
