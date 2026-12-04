package com.farmaciamaya.service;

import at.favre.lib.crypto.bcrypt.BCrypt;
import com.farmaciamaya.db.DataAccessException;
import com.farmaciamaya.db.Database;
import com.farmaciamaya.model.Role;
import com.farmaciamaya.model.User;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;

/** Cuentas de usuario, inicio de sesión y permisos. */
public final class UserService {

    public static final int MIN_PASSWORD_LENGTH = 8;
    private static final Pattern USERNAME = Pattern.compile("[a-zA-Z0-9._-]{3,30}");
    private static final int BCRYPT_COST = 12;

    private final Database db;

    public UserService(Database db) {
        this.db = db;
    }

    public boolean hasUsers() {
        return db.query(c -> {
            try (Statement s = c.createStatement();
                 ResultSet rs = s.executeQuery("SELECT COUNT(*) FROM users")) {
                return rs.getInt(1) > 0;
            }
        });
    }

    public User createUser(String username, String fullName, String password, Role role) {
        String cleanUsername = username == null ? "" : username.trim();
        String cleanName = fullName == null ? "" : fullName.trim();
        if (!USERNAME.matcher(cleanUsername).matches()) {
            throw new AppException("El usuario debe tener de 3 a 30 caracteres: letras, números, punto, guion o guion bajo.");
        }
        if (cleanName.isEmpty()) {
            throw new AppException("Escribe el nombre completo.");
        }
        validatePassword(password);
        Objects.requireNonNull(role, "role");
        String hash = hash(password);
        try {
            long id = db.inTransaction(c -> {
                try (PreparedStatement ps = c.prepareStatement(
                        "INSERT INTO users (username, full_name, password_hash, role) VALUES (?, ?, ?, ?)",
                        Statement.RETURN_GENERATED_KEYS)) {
                    ps.setString(1, cleanUsername);
                    ps.setString(2, cleanName);
                    ps.setString(3, hash);
                    ps.setString(4, role.name());
                    ps.executeUpdate();
                    return Database.generatedId(ps);
                }
            });
            return new User(id, cleanUsername, cleanName, role, true);
        } catch (DataAccessException e) {
            if (e.isUniqueViolation()) {
                throw new AppException("Ya existe el usuario \"" + cleanUsername + "\".");
            }
            throw e;
        }
    }

    /** Devuelve el usuario si las credenciales son correctas y la cuenta está activa. */
    public Optional<User> authenticate(String username, String password) {
        if (username == null || username.isBlank() || password == null || password.isEmpty()) {
            return Optional.empty();
        }
        return db.query(c -> {
            try (PreparedStatement ps = c.prepareStatement(
                    "SELECT id, username, full_name, role, active, password_hash FROM users WHERE username = ?")) {
                ps.setString(1, username.trim());
                try (ResultSet rs = ps.executeQuery()) {
                    if (!rs.next() || !rs.getBoolean("active")) {
                        return Optional.empty();
                    }
                    boolean verified = BCrypt.verifyer()
                            .verify(password.toCharArray(), rs.getString("password_hash")).verified;
                    return verified ? Optional.of(map(rs)) : Optional.empty();
                }
            }
        });
    }

    /** Valida las credenciales de un administrador activo, para autorizar operaciones de un cajero. */
    public User authorizeAdmin(String username, String password) {
        return authenticate(username, password)
                .filter(User::isAdmin)
                .orElseThrow(() -> new AppException("Usuario o contraseña de administrador incorrectos."));
    }

    public List<User> listUsers() {
        return db.query(c -> {
            try (Statement s = c.createStatement();
                 ResultSet rs = s.executeQuery(
                         "SELECT id, username, full_name, role, active FROM users ORDER BY full_name")) {
                List<User> users = new ArrayList<>();
                while (rs.next()) {
                    users.add(map(rs));
                }
                return users;
            }
        });
    }

    public void setActive(long userId, boolean active, User actor) {
        if (!active && userId == actor.id()) {
            throw new AppException("No puedes desactivar tu propia cuenta.");
        }
        db.inTransaction(c -> {
            if (!active && isAdmin(c, userId) && countOtherActiveAdmins(c, userId) == 0) {
                throw new AppException("Debe quedar al menos un administrador activo.");
            }
            try (PreparedStatement ps = c.prepareStatement("UPDATE users SET active = ? WHERE id = ?")) {
                ps.setBoolean(1, active);
                ps.setLong(2, userId);
                ps.executeUpdate();
            }
            return null;
        });
    }

    public void resetPassword(long userId, String newPassword) {
        validatePassword(newPassword);
        String hash = hash(newPassword);
        db.inTransaction(c -> {
            try (PreparedStatement ps = c.prepareStatement("UPDATE users SET password_hash = ? WHERE id = ?")) {
                ps.setString(1, hash);
                ps.setLong(2, userId);
                ps.executeUpdate();
            }
            return null;
        });
    }

    private static void validatePassword(String password) {
        if (password == null || password.length() < MIN_PASSWORD_LENGTH) {
            throw new AppException("La contraseña debe tener al menos " + MIN_PASSWORD_LENGTH + " caracteres.");
        }
    }

    private static String hash(String password) {
        return BCrypt.withDefaults().hashToString(BCRYPT_COST, password.toCharArray());
    }

    private static boolean isAdmin(java.sql.Connection c, long userId) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("SELECT role FROM users WHERE id = ?")) {
            ps.setLong(1, userId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() && Role.ADMIN.name().equals(rs.getString(1));
            }
        }
    }

    private static int countOtherActiveAdmins(java.sql.Connection c, long excludedId) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "SELECT COUNT(*) FROM users WHERE role = 'ADMIN' AND active = 1 AND id <> ?")) {
            ps.setLong(1, excludedId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.getInt(1);
            }
        }
    }

    private static User map(ResultSet rs) throws SQLException {
        return new User(
                rs.getLong("id"),
                rs.getString("username"),
                rs.getString("full_name"),
                Role.valueOf(rs.getString("role")),
                rs.getBoolean("active"));
    }
}
