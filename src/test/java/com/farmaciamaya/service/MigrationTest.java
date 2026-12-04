package com.farmaciamaya.service;

import com.farmaciamaya.db.Database;
import com.farmaciamaya.model.Role;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Una base de datos de la versión 0.1 debe actualizarse sola al abrirla con la versión nueva. */
class MigrationTest {

    @TempDir
    Path temp;

    @Test
    void upgradesAVersion1DatabaseKeepingItsData() throws Exception {
        Path file = temp.resolve("farmacia.db");
        try (Database db = Database.open(file)) {
            new UserService(db).createUser("admin", "Admin", "secreto123", Role.ADMIN);
        }
        // Deja la base de datos como la dejaba la versión 0.1
        try (Connection c = DriverManager.getConnection("jdbc:sqlite:" + file);
             Statement s = c.createStatement()) {
            s.execute("DROP TABLE return_items");
            s.execute("DROP TABLE returns");
            s.execute("PRAGMA user_version = 1");
        }

        try (Database db = Database.open(file)) {
            assertTrue(new UserService(db).authenticate("admin", "secreto123").isPresent(), "los datos se conservan");
            int version = db.query(c -> {
                try (Statement s = c.createStatement(); ResultSet rs = s.executeQuery("PRAGMA user_version")) {
                    return rs.getInt(1);
                }
            });
            assertEquals(2, version);
            int tables = db.query(c -> {
                try (Statement s = c.createStatement(); ResultSet rs = s.executeQuery(
                        "SELECT COUNT(*) FROM sqlite_master WHERE type = 'table' AND name IN ('returns', 'return_items')")) {
                    return rs.getInt(1);
                }
            });
            assertEquals(2, tables);
        }
    }
}
