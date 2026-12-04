package com.farmaciamaya.db;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.stream.Collectors;

/**
 * Conexión única a SQLite (la app corre en una sola caja) y migraciones del esquema.
 * La versión del esquema se guarda en {@code PRAGMA user_version}.
 */
public final class Database implements AutoCloseable {

    /** Scripts en orden. Para cambiar el esquema, agrega uno nuevo al final; nunca edites los anteriores. */
    private static final String[] MIGRATIONS = {
            "/db/V1__init.sql",
            "/db/V2__devoluciones.sql",
            "/db/V3__formas_de_pago.sql",
            "/db/V4__compras.sql",
    };

    private final Connection connection;

    private Database(Connection connection) {
        this.connection = connection;
    }

    public static Database open(Path file) {
        return open(file, MIGRATIONS.length);
    }

    /** Abre aplicando solo las primeras {@code schemaVersion} migraciones. Sirve para probar actualizaciones. */
    public static Database open(Path file, int schemaVersion) {
        try {
            Path parent = file.toAbsolutePath().getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            return init(DriverManager.getConnection("jdbc:sqlite:" + file.toAbsolutePath()), true, schemaVersion);
        } catch (IOException | SQLException e) {
            throw new DataAccessException("No se pudo abrir la base de datos " + file, e);
        }
    }

    /** Base de datos temporal, para pruebas. */
    public static Database inMemory() {
        try {
            return init(DriverManager.getConnection("jdbc:sqlite::memory:"), false, MIGRATIONS.length);
        } catch (SQLException e) {
            throw new DataAccessException("No se pudo crear la base de datos en memoria", e);
        }
    }

    private static Database init(Connection connection, boolean wal, int schemaVersion) throws SQLException {
        try (Statement s = connection.createStatement()) {
            s.execute("PRAGMA foreign_keys = ON");
            if (wal) {
                s.execute("PRAGMA journal_mode = WAL");
            }
        }
        Database db = new Database(connection);
        db.migrate(Math.min(schemaVersion, MIGRATIONS.length));
        return db;
    }

    public static int latestSchemaVersion() {
        return MIGRATIONS.length;
    }

    private void migrate(int targetVersion) throws SQLException {
        int version;
        try (Statement s = connection.createStatement();
             ResultSet rs = s.executeQuery("PRAGMA user_version")) {
            version = rs.getInt(1);
        }
        for (int i = version; i < targetVersion; i++) {
            String script = readScript(MIGRATIONS[i]);
            int target = i + 1;
            inTransaction(c -> {
                try (Statement s = c.createStatement()) {
                    for (String sql : script.split(";")) {
                        if (!sql.isBlank()) {
                            s.execute(sql);
                        }
                    }
                    s.execute("PRAGMA user_version = " + target);
                }
                return null;
            });
        }
    }

    private static String readScript(String resource) {
        try (InputStream in = Database.class.getResourceAsStream(resource)) {
            if (in == null) {
                throw new IllegalStateException("No se encontró la migración " + resource);
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8).lines()
                    .filter(line -> !line.trim().startsWith("--"))
                    .collect(Collectors.joining("\n"));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Ejecuta una consulta sin transacción explícita. */
    public <T> T query(SqlWork<T> work) {
        try {
            return work.run(connection);
        } catch (SQLException e) {
            throw new DataAccessException("Error en la base de datos: " + e.getMessage(), e);
        }
    }

    /** Ejecuta todo el trabajo como una unidad: si algo falla, no se guarda nada. */
    public <T> T inTransaction(SqlWork<T> work) {
        try {
            connection.setAutoCommit(false);
            try {
                T result = work.run(connection);
                connection.commit();
                return result;
            } catch (SQLException | RuntimeException e) {
                connection.rollback();
                throw e;
            } finally {
                connection.setAutoCommit(true);
            }
        } catch (SQLException e) {
            throw new DataAccessException("Error en la base de datos: " + e.getMessage(), e);
        }
    }

    public static long generatedId(PreparedStatement ps) throws SQLException {
        try (ResultSet keys = ps.getGeneratedKeys()) {
            if (!keys.next()) {
                throw new SQLException("La base de datos no devolvió el id generado");
            }
            return keys.getLong(1);
        }
    }

    @Override
    public void close() {
        try {
            connection.close();
        } catch (SQLException e) {
            throw new DataAccessException("No se pudo cerrar la base de datos", e);
        }
    }

    @FunctionalInterface
    public interface SqlWork<T> {
        T run(Connection connection) throws SQLException;
    }
}
