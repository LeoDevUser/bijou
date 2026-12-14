package com.bijou.backend.services;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

import com.bijou.backend.entities.Province;
import com.bijou.backend.exception.AppException;

class CanadianAddressTest {

    @Test
    void normalisesPostalCodes() {
        assertEquals("H2X 1Y4", CanadianAddress.postalCode("h2x1y4"));
        assertEquals("H2X 1Y4", CanadianAddress.postalCode(" H2X  1Y4 "));
        assertEquals("K1A 0B1", CanadianAddress.postalCode("K1A 0B1"));
    }

    @Test
    void rejectsInvalidPostalCodes() {
        for (String bad : new String[] { null, "", "12345", "H2X 1Y", "D2X 1Y4", "W1A 0B1", "H2O 1Y4" }) {
            assertThrows(AppException.class, () -> CanadianAddress.postalCode(bad), String.valueOf(bad));
        }
    }

    @Test
    void parsesProvinceCodes() {
        assertEquals(Province.QC, CanadianAddress.province(" qc "));
        assertThrows(AppException.class, () -> CanadianAddress.province("Quebec"));
        assertThrows(AppException.class, () -> CanadianAddress.province(null));
    }
}
