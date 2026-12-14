package com.bijou.backend.services;

import java.util.regex.Pattern;

import org.springframework.http.HttpStatus;

import com.bijou.backend.entities.Province;
import com.bijou.backend.exception.AppException;

/** Validation and normalisation for the Canadian addresses orders ship to. */
public final class CanadianAddress {

    /** A1A 1A1 — letters D, F, I, O, Q, U never appear; W and Z never lead. */
    private static final Pattern POSTAL_CODE =
        Pattern.compile("^[ABCEGHJ-NPRSTVXY]\\d[ABCEGHJ-NPRSTV-Z] ?\\d[ABCEGHJ-NPRSTV-Z]\\d$");

    private CanadianAddress() {}

    /** Parses the submitted province code, or rejects the request. */
    public static Province province(String code) {
        return Province.fromCode(code)
            .orElseThrow(() -> new AppException(HttpStatus.BAD_REQUEST, "PROVINCE_INVALID"));
    }

    /** Uppercases and formats as "A1A 1A1", or rejects the request. */
    public static String postalCode(String raw) {
        String pc = raw == null ? "" : raw.trim().toUpperCase().replaceAll("\\s+", "");
        if (pc.length() == 6) pc = pc.substring(0, 3) + " " + pc.substring(3);
        if (!POSTAL_CODE.matcher(pc).matches()) {
            throw new AppException(HttpStatus.BAD_REQUEST, "POSTAL_CODE_INVALID");
        }
        return pc;
    }
}
