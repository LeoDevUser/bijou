package com.bijou.backend.services;

import java.util.List;

/**
 * @param state destination province code (e.g. "QC"); drives both the tax rates
 *              and the shipping zone
 */
public record TaxPreviewRequest(
    List<OrderItemRequest> items,
    String state
) {}
