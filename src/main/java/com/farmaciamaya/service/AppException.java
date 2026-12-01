package com.farmaciamaya.service;

/** Error de negocio con un mensaje pensado para mostrarse tal cual al usuario. */
public class AppException extends RuntimeException {

    public AppException(String message) {
        super(message);
    }
}
