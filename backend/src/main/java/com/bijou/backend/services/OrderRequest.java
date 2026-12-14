package com.bijou.backend.services;

import java.util.List;

/** Shipping address is always in Canada; {@code state} is the province code (e.g. "QC"). */
public record OrderRequest(
    List<OrderItemRequest> items,
    String addressLine1,
    String addressLine2,
    String city,
    String state,
    String postalCode
){}
