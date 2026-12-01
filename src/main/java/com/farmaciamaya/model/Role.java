package com.farmaciamaya.model;

public enum Role {
    ADMIN("Administrador"),
    CAJERO("Cajero");

    private final String label;

    Role(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    @Override
    public String toString() {
        return label;
    }
}
