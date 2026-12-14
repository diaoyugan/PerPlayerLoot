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
            if (this.loader == null) {
                URL resource = getClass().getResource("/META-INF/maven/io.github.willena/sqlite-jdbc/pom.properties");
                if (resource == null || !(resource.openConnection() instanceof JarURLConnection jar)) {
                    throw new SQLException("SQLite3 Multiple Ciphers driver not found.");
                }
                this.loader = new URLClassLoader(new URL[] {jar.getJarFileURL()}, ClassLoader.getPlatformClassLoader());
            }
            // Only a recognized plaintext database may be rekeyed. Never retry a failed key as plaintext.
            boolean migrate = encrypt && hasPlaintextHeader(file);
            if (migrate) {
                try (Connection plain = connect(file, ""); Statement statement = plain.createStatement()) {
                    // SQLite3MC requires rollback journaling during rekey. This also checkpoints any old WAL.
                    requireResult(statement, "PRAGMA journal_mode=DELETE", "delete");
                    requireResult(statement, "PRAGMA rekey = '" + password.replace("'", "''") + "'", "ok");
                }
            }
            return connect(file, encrypt ? password : "");
        } catch (IOException | ReflectiveOperationException exception) {
            throw new SQLException("Could not initialize the SQLite encryption driver.", exception);
        }
    }

    private Connection connect(final Path file, final String key) throws ReflectiveOperationException, SQLException {
        Properties properties = new Properties();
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
                throw new SQLException("Could not encrypt the existing SQLite database.");
            }
        }
    }

    @Override
    public void close() throws IOException {
        if (this.loader != null) this.loader.close();
    }
}
