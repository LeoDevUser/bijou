package com.bijou.backend.services;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.math.BigDecimal;

import org.junit.jupiter.api.Test;

import com.bijou.backend.entities.Province;

/** Canadian sales tax for a Quebec-based seller: GST/HST by destination, QST in Quebec only. */
class TaxServiceTest {

    private static final BigDecimal SUBTOTAL = new BigDecimal("100.00");
    private static final BigDecimal SHIPPING = new BigDecimal("15.00");

    private static TaxResult registered(Province province) {
        return TaxService.calculate(province, SUBTOTAL, SHIPPING, true, true);
    }

    @Test
    void quebecPaysGstAndQstOnItemsPlusShipping() {
        TaxResult r = registered(Province.QC);
        assertEquals(new BigDecimal("5.75"), r.gstHstAmount());   // 5 % of 115
        assertEquals(new BigDecimal("11.47"), r.qstAmount());     // 9.975 % of 115 = 11.47125
        assertEquals(new BigDecimal("17.22"), r.total());
    }

    @Test
    void hstProvincesPayHstAndNoQst() {
        assertEquals(new BigDecimal("14.95"), registered(Province.ON).gstHstAmount()); // 13 %
        assertEquals(new BigDecimal("16.10"), registered(Province.NS).gstHstAmount()); // 14 %
        assertEquals(new BigDecimal("17.25"), registered(Province.NB).gstHstAmount()); // 15 %
        assertEquals(new BigDecimal("0.00"), registered(Province.ON).qstAmount());
    }

    @Test
    void gstOnlyProvincesPayFivePercent() {
        for (Province p : new Province[] { Province.AB, Province.BC, Province.MB, Province.SK, Province.YT }) {
            TaxResult r = registered(p);
            assertEquals(new BigDecimal("5.75"), r.gstHstAmount(), p.name());
            assertEquals(new BigDecimal("0.00"), r.qstAmount(), p.name());
        }
    }

    @Test
    void unregisteredSmallSupplierChargesNothing() {
        TaxResult r = TaxService.calculate(Province.QC, SUBTOTAL, SHIPPING, false, false);
        assertEquals(new BigDecimal("0.00"), r.total());
    }

    @Test
    void registrationsAreIndependent() {
        TaxResult gstOnly = TaxService.calculate(Province.QC, SUBTOTAL, SHIPPING, true, false);
        assertEquals(new BigDecimal("5.75"), gstOnly.gstHstAmount());
        assertEquals(new BigDecimal("0.00"), gstOnly.qstAmount());
    }

    @Test
    void freeShippingLeavesOnlyTheItemsTaxed() {
        TaxResult r = TaxService.calculate(Province.QC, SUBTOTAL, BigDecimal.ZERO, true, true);
        assertEquals(new BigDecimal("5.00"), r.gstHstAmount());
        assertEquals(new BigDecimal("9.98"), r.qstAmount());     // 9.975 rounds half-up
    }
}
