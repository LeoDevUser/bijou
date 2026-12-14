package com.bijou.backend.services;

import java.math.BigDecimal;

/**
 * Sales tax on an order, in CAD.
 *
 * @param gstHstAmount GST (5 %) or HST, depending on the destination province
 * @param qstAmount    Quebec sales tax; zero outside Quebec
 */
public record TaxResult(BigDecimal gstHstAmount, BigDecimal qstAmount) {
    public BigDecimal total() {
        return gstHstAmount.add(qstAmount);
    }
}
