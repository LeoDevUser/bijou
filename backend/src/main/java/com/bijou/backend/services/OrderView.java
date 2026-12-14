package com.bijou.backend.services;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

import com.bijou.backend.entities.Country;
import com.bijou.backend.entities.Status;

public record OrderView(
    String addressLine1,
    String addressLine2,
    String city,
    String state,          // province code, e.g. "QC"
    String postalCode,
    String email,
    String firstName,
    String lastName,
    List<OrderItemView> items,
    String tracking,
    BigDecimal total,      // CAD
    LocalDateTime createdAt,
    Status status,
    Long id,
    Country country,
    BigDecimal gstHstAmount,
    BigDecimal qstAmount,
    BigDecimal shippingFee,
    // Admin-only: how the order splits between stores. Null on customer-facing views.
    List<StoreShareView> storeShares
){}
