package com.bijou.backend.entities;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.Optional;

/**
 * Canadian provinces and territories, with the federal sales tax that applies to
 * goods shipped there and the shipping zone they fall in.
 *
 * <p>GST/HST follows the destination (place of supply): a Quebec-based seller
 * charges 13 % HST on an order shipped to Ontario and 5 % GST on one shipped to
 * Alberta. QST applies only to orders shipped to Quebec and lives in TaxService.
 * BC/MB/SK provincial sales taxes are not collected: an out-of-province seller only
 * has to register for them above each province's sales threshold.</p>
 *
 * <p>Rates as of 2026 (Nova Scotia HST dropped to 14 % on April 1, 2025). Have the
 * client's accountant confirm them before launch.</p>
 *
 * <p>The {@code code} is what the frontend submits as the address "state"
 * (see frontend/src/data/addressOptions.ts).</p>
 */
public enum Province {
    AB("Alberta",                   "0.05",  false, false),
    BC("British Columbia",          "0.05",  false, false),
    MB("Manitoba",                  "0.05",  false, false),
    NB("New Brunswick",             "0.15",  true,  false),
    NL("Newfoundland and Labrador", "0.15",  true,  false),
    NS("Nova Scotia",               "0.14",  true,  false),
    NT("Northwest Territories",     "0.05",  false, true),
    NU("Nunavut",                   "0.05",  false, true),
    ON("Ontario",                   "0.13",  true,  false),
    PE("Prince Edward Island",      "0.15",  true,  false),
    QC("Quebec",                    "0.05",  false, false),
    SK("Saskatchewan",              "0.05",  false, false),
    YT("Yukon",                     "0.05",  false, true);

    private final String displayName;
    private final BigDecimal gstHstRate;
    private final boolean hst;
    private final boolean extendedShippingZone;

    Province(String displayName, String gstHstRate, boolean hst, boolean extendedShippingZone) {
        this.displayName = displayName;
        this.gstHstRate = new BigDecimal(gstHstRate);
        this.hst = hst;
        this.extendedShippingZone = extendedShippingZone;
    }

    public String getDisplayName() { return displayName; }

    /** GST (5 %) or the combined HST rate for participating provinces. */
    public BigDecimal getGstHstRate() { return gstHstRate; }

    /** True for HST provinces: the federal line is labelled HST instead of GST. */
    public boolean isHst() { return hst; }

    /** Territories: small-package labels cost well above the national average. */
    public boolean isExtendedShippingZone() { return extendedShippingZone; }

    /** Parses a submitted province code ("QC", " qc "); empty for anything else. */
    public static Optional<Province> fromCode(String code) {
        if (code == null) return Optional.empty();
        String c = code.trim().toUpperCase();
        return Arrays.stream(values()).filter(p -> p.name().equals(c)).findFirst();
    }
}
