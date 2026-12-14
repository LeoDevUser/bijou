package com.bijou.backend.services;

import java.math.BigDecimal;

/** All amounts in CAD. */
public record TaxPreviewResponse(
    BigDecimal subtotal,
    BigDecimal shippingFee,
    BigDecimal gstHstAmount,
    BigDecimal qstAmount,
    BigDecimal total
) {}
