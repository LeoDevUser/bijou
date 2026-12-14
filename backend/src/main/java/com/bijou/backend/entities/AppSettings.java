package com.bijou.backend.entities;

import java.math.BigDecimal;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "app_settings")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AppSettings {

    @Id
    private Long id;

    private boolean smtpRelayEnabled;

    /** Human-readable reason the relay was auto-disabled, null when enabled. */
    private String disabledReason;

    /** When true, Stripe runs against live credentials (real charges); false = test mode. */
    private boolean stripeLiveMode;

    /** Flat shipping fee (CAD) for the provinces. */
    private BigDecimal standardShippingFee;

    /** Flat shipping fee (CAD) for the territories (YT, NT, NU). */
    private BigDecimal extendedShippingFee;

    /** Item subtotal (CAD) at or above which shipping is free. */
    private BigDecimal freeShippingThreshold;

    /**
     * Registered for GST/HST. A small supplier (under $30,000 of sales over four
     * consecutive quarters) may stay unregistered, and then must not charge it.
     */
    private boolean gstHstRegistered;

    /** Registered for QST: charged on orders shipped to Quebec. */
    private boolean qstRegistered;

    /** Public customer-service address shown on the policy pages and in emails. */
    private String contactEmail;
}
