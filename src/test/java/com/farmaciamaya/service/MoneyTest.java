package com.farmaciamaya.service;

import com.farmaciamaya.model.Money;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class MoneyTest {

    @Test
    void parsesCommonFormats() {
        assertEquals(12_500, Money.parse("125"));
        assertEquals(12_550, Money.parse("125.5"));
        assertEquals(125_000, Money.parse("$1,250.00"));
        assertEquals(1, Money.parse("0.005"));
    }

    @Test
    void rejectsInvalidAmounts() {
        assertThrows(IllegalArgumentException.class, () -> Money.parse(""));
        assertThrows(IllegalArgumentException.class, () -> Money.parse("abc"));
        assertThrows(IllegalArgumentException.class, () -> Money.parse("-5"));
    }

    @Test
    void formatParsesBack() {
        assertEquals(123_456, Money.parse(Money.format(123_456)));
    }

    @Test
    void extractsIncludedTax() {
        assertEquals(1_600, Money.taxIncluded(11_600, 16));
        assertEquals(0, Money.taxIncluded(11_600, 0));
        assertEquals(14, Money.taxIncluded(100, 16));
    }
}
