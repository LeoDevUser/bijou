package com.bijou.backend.services;

import java.math.BigDecimal;
import java.math.RoundingMode;

import org.springframework.stereotype.Service;

import com.bijou.backend.entities.AppSettings;
import com.bijou.backend.entities.Province;

import lombok.RequiredArgsConstructor;

/**
 * Canadian sales tax for a Quebec-based seller shipping within Canada.
 *
 * <ul>
 *   <li><b>GST/HST</b>, when the business is registered: the destination province's
 *       rate (5 % GST, or 13–15 % HST in the participating provinces).</li>
 *   <li><b>QST</b> (9.975 %), when registered: orders shipped to Quebec only.</li>
 *   <li>Neither, when not registered. A small supplier (under $30,000 of sales over
 *       four consecutive quarters) does not have to register and then must not
 *       charge either tax.</li>
 * </ul>
 *
 * <p>The tax base is the item subtotal plus shipping: a delivery charge billed by
 * the seller follows the tax status of the goods. Each tax is computed on that base
 * separately and rounded to the cent. Registration lives in AppSettings and is
 * toggled from the admin panel.</p>
 */
@Service
@RequiredArgsConstructor
public class TaxService {

    public static final BigDecimal QST_RATE = new BigDecimal("0.09975");

    private final AppSettingsService appSettingsService;

    /**
     * @param province destination province
     * @param subtotal item subtotal in CAD (after discounts)
     * @param shipping shipping fee in CAD
     */
    public TaxResult calculate(Province province, BigDecimal subtotal, BigDecimal shipping) {
        AppSettings cfg = appSettingsService.taxConfig();
        return calculate(province, subtotal, shipping, cfg.isGstHstRegistered(), cfg.isQstRegistered());
    }

    /** Pure calculation, independent of the stored registration flags. */
    public static TaxResult calculate(Province province, BigDecimal subtotal, BigDecimal shipping,
                                      boolean gstHstRegistered, boolean qstRegistered) {
        BigDecimal base = subtotal.add(shipping);
        BigDecimal gstHst = gstHstRegistered
            ? base.multiply(province.getGstHstRate())
            : BigDecimal.ZERO;
        BigDecimal qst = qstRegistered && province == Province.QC
            ? base.multiply(QST_RATE)
            : BigDecimal.ZERO;
        return new TaxResult(
            gstHst.setScale(2, RoundingMode.HALF_UP),
            qst.setScale(2, RoundingMode.HALF_UP));
    }
}
