package com.farmaciamaya.model;

public record User(long id, String username, String fullName, Role role, boolean active) {

    public boolean isAdmin() {
        return role == Role.ADMIN;
    }
}
