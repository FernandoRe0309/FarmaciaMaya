package com.farmaciamaya.model;

import java.time.LocalDate;

public record Lot(long id, long productId, String lotNumber, LocalDate expiryDate, int quantity) {

    public boolean isExpired(LocalDate today) {
        return expiryDate.isBefore(today);
    }
}
