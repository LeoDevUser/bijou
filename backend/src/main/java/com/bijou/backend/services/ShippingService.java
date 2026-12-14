package com.bijou.backend.services;

import java.math.BigDecimal;
import java.math.RoundingMode;

import org.springframework.stereotype.Service;

import com.bijou.backend.entities.AppSettings;
import com.bijou.backend.entities.Province;

import lombok.RequiredArgsConstructor;

/**
 * Shipping fee within Canada.
 *
 * Two flat zones (the provinces, and the territories, where small-package labels
 * cost well above the national average), plus free shipping above a configurable
 * item-subtotal threshold. All three amounts (CAD) live in AppSettings and are
 * editable from the admin panel.
 */
@Service
@RequiredArgsConstructor
public class ShippingService {

    private final AppSettingsService appSettingsService;

    /**
     * @param province destination province; null (not chosen yet, e.g. in the
     *                 checkout preview) quotes the standard zone
     * @param subtotal item subtotal in CAD (pre-tax)
     * @return shipping fee in CAD, 0 when the free-shipping threshold is met
     */
    public BigDecimal fee(Province province, BigDecimal subtotal) {
        AppSettings cfg = appSettingsService.shippingConfig();
        if (subtotal.compareTo(cfg.getFreeShippingThreshold()) >= 0) {
            return BigDecimal.ZERO.setScale(2);
        }
        BigDecimal fee = province != null && province.isExtendedShippingZone()
            ? cfg.getExtendedShippingFee()
            : cfg.getStandardShippingFee();
        return fee.setScale(2, RoundingMode.HALF_UP);
    }
}
