package com.bijou.backend.services;

/** {@code state} is the province code (e.g. "QC"). The country is always Canada. */
public record AddressRequest(
    String addressLine1,
    String addressLine2,
    String city,
    String state,
    String postalCode,
    String phoneNumber
) {}
