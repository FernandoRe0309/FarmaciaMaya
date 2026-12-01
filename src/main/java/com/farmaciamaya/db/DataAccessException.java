package com.farmaciamaya.db;

import java.sql.SQLException;

/** Error técnico de la base de datos (no es culpa del usuario). */
public class DataAccessException extends RuntimeException {

    private static final int SQLITE_CONSTRAINT = 19;

    public DataAccessException(String message, Throwable cause) {
        super(message, cause);
    }

    /** Indica si el error se debe a un valor repetido en una columna UNIQUE. */
    public boolean isUniqueViolation() {
        return getCause() instanceof SQLException e
                && e.getErrorCode() == SQLITE_CONSTRAINT
                && e.getMessage() != null
                && e.getMessage().contains("UNIQUE");
    }
}
