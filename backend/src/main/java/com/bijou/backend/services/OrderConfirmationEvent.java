package com.bijou.backend.services;

import java.math.BigDecimal;
import java.util.List;

import com.bijou.backend.entities.Language;

/** All amounts in CAD. {@code province} is the destination province code (labels GST vs HST). */
public record OrderConfirmationEvent(
    String email,
    String firstName,
    Language language,
    Long orderId,
    List<ItemLine> items,
    BigDecimal total,
    BigDecimal gstHstAmount,
    BigDecimal qstAmount,
    BigDecimal shippingFee,
    String addressLine1,
    String city,
    String province,
    String postalCode
) {
    public record ItemLine(String name, int quantity, BigDecimal unitPrice) {}
}
