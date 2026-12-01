package com.farmaciamaya.service;

import com.farmaciamaya.db.Database;
import com.farmaciamaya.model.Role;
import com.farmaciamaya.model.User;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class UserServiceTest {

    private Database db;
    private UserService users;

    @BeforeEach
    void setUp() {
        db = Database.inMemory();
        users = new UserService(db);
    }

    @AfterEach
    void tearDown() {
        db.close();
    }

    @Test
    void authenticatesWithCorrectPasswordOnly() {
        assertFalse(users.hasUsers());
        users.createUser("admin", "Administradora", "secreto123", Role.ADMIN);

        assertTrue(users.hasUsers());
        assertTrue(users.authenticate("admin", "secreto123").isPresent());
        assertTrue(users.authenticate("ADMIN", "secreto123").isPresent(), "el usuario no distingue mayúsculas");
        assertFalse(users.authenticate("admin", "otra-cosa").isPresent());
        assertFalse(users.authenticate("nadie", "secreto123").isPresent());
    }

    @Test
    void doesNotStorePlainPasswords() {
        users.createUser("admin", "Administradora", "secreto123", Role.ADMIN);
        String stored = db.query(c -> {
            try (var s = c.createStatement(); var rs = s.executeQuery("SELECT password_hash FROM users")) {
                return rs.getString(1);
            }
        });
        assertFalse(stored.contains("secreto123"));
        assertTrue(stored.startsWith("$2"));
    }

    @Test
    void deactivatedUsersCannotLogIn() {
        User admin = users.createUser("admin", "Administradora", "secreto123", Role.ADMIN);
        User cajero = users.createUser("caja1", "Cajero", "secreto123", Role.CAJERO);

        users.setActive(cajero.id(), false, admin);
        assertFalse(users.authenticate("caja1", "secreto123").isPresent());

        users.setActive(cajero.id(), true, admin);
        assertTrue(users.authenticate("caja1", "secreto123").isPresent());
    }

    @Test
    void keepsAtLeastOneActiveAdmin() {
        User admin = users.createUser("admin", "Administradora", "secreto123", Role.ADMIN);
        User other = users.createUser("admin2", "Otra admin", "secreto123", Role.ADMIN);

        assertThrows(AppException.class, () -> users.setActive(admin.id(), false, admin),
                "nadie puede desactivarse a sí mismo");
        users.setActive(other.id(), false, admin);
        users.setActive(other.id(), true, admin);
        users.setActive(admin.id(), false, other);
        AppException error = assertThrows(AppException.class, () -> users.setActive(other.id(), false, admin));
        assertTrue(error.getMessage().contains("administrador"));
    }

    @Test
    void validatesInput() {
        assertThrows(AppException.class, () -> users.createUser("ab", "Nombre", "secreto123", Role.CAJERO));
        assertThrows(AppException.class, () -> users.createUser("caja1", "", "secreto123", Role.CAJERO));
        assertThrows(AppException.class, () -> users.createUser("caja1", "Nombre", "corta", Role.CAJERO));
        users.createUser("caja1", "Nombre", "secreto123", Role.CAJERO);
        AppException duplicate = assertThrows(AppException.class,
                () -> users.createUser("CAJA1", "Otro", "secreto123", Role.CAJERO));
        assertTrue(duplicate.getMessage().contains("Ya existe"));
    }

    @Test
    void resetsPassword() {
        User cajero = users.createUser("caja1", "Cajero", "secreto123", Role.CAJERO);
        users.resetPassword(cajero.id(), "nueva-clave");
        assertFalse(users.authenticate("caja1", "secreto123").isPresent());
        assertEquals(cajero.id(), users.authenticate("caja1", "nueva-clave").orElseThrow().id());
    }
}
