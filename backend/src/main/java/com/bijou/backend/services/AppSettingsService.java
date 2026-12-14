package com.bijou.backend.services;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.bijou.backend.entities.AppSettings;
import com.bijou.backend.exception.AppException;
import com.bijou.backend.repositories.AppSettingsRepository;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Service
@RequiredArgsConstructor
@Slf4j
public class AppSettingsService {

    private final AppSettingsRepository repository;
    private final StripeModeService stripeModeService;

    private AppSettings load() {
        return repository.findById(1L)
            .orElseThrow(() -> new AppException(HttpStatus.INTERNAL_SERVER_ERROR, "APP_SETTINGS_NOT_FOUND"));
    }

    private AppSettingsView toView(AppSettings s) {
        return new AppSettingsView(
            s.isSmtpRelayEnabled(), s.getDisabledReason(),
            s.isStripeLiveMode(), stripeModeService.liveConfigured(),
            s.getStandardShippingFee(), s.getExtendedShippingFee(), s.getFreeShippingThreshold(),
            s.isGstHstRegistered(), s.isQstRegistered(), contactEmail(s));
    }

    /** Used until the admin saves one; the column is null on databases created before it existed. */
    public static final String DEFAULT_CONTACT_EMAIL = "veronica_salazar18@gmail.com";

    private static final java.util.regex.Pattern EMAIL =
        java.util.regex.Pattern.compile("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$");

    private static String contactEmail(AppSettings s) {
        String e = s.getContactEmail();
        return e == null || e.isBlank() ? DEFAULT_CONTACT_EMAIL : e;
    }

    @Transactional(readOnly = true)
    public String contactEmail() {
        return contactEmail(load());
    }

    @Transactional
    public AppSettingsView setContactEmail(String email) {
        String e = email == null ? "" : email.trim();
        if (e.length() > 254 || !EMAIL.matcher(e).matches()) {
            throw new AppException(HttpStatus.BAD_REQUEST, "CONTACT_EMAIL_INVALID");
        }
        AppSettings s = load();
        s.setContactEmail(e);
        log.info("contact email updated");
        return toView(repository.save(s));
    }

    @Transactional(readOnly = true)
    public AppSettingsView get() {
        return toView(load());
    }

    /** Storefront view: shipping fees and tax registration, no operational flags. */
    @Transactional(readOnly = true)
    public PublicSettingsView getPublic() {
        AppSettings s = load();
        return new PublicSettingsView(
            s.getStandardShippingFee(), s.getExtendedShippingFee(), s.getFreeShippingThreshold(),
            s.isGstHstRegistered(), s.isQstRegistered(), contactEmail(s));
    }

    @Transactional(readOnly = true)
    public boolean isRelayEnabled() {
        return load().isSmtpRelayEnabled();
    }

    @Transactional
    public AppSettingsView setRelayEnabled(boolean enabled) {
        AppSettings s = load();
        s.setSmtpRelayEnabled(enabled);
        if (enabled) {
            s.setDisabledReason(null);
            log.info("SMTP relay manually enabled");
        } else {
            log.info("SMTP relay manually disabled");
        }
        return toView(repository.save(s));
    }

    @Transactional
    public AppSettingsView setGstHstRegistered(boolean registered) {
        AppSettings s = load();
        s.setGstHstRegistered(registered);
        log.info("GST/HST registration {}", registered ? "enabled" : "disabled");
        return toView(repository.save(s));
    }

    @Transactional
    public AppSettingsView setQstRegistered(boolean registered) {
        AppSettings s = load();
        s.setQstRegistered(registered);
        log.info("QST registration {}", registered ? "enabled" : "disabled");
        return toView(repository.save(s));
    }

    @Transactional(readOnly = true)
    public AppSettings taxConfig() {
        return load();
    }

    @Transactional
    public AppSettingsView setStripeLiveMode(boolean live) {
        if (live && !stripeModeService.liveConfigured()) {
            throw new AppException(HttpStatus.BAD_REQUEST, "STRIPE_LIVE_NOT_CONFIGURED");
        }
        AppSettings s = load();
        s.setStripeLiveMode(live);
        AppSettingsView view = toView(repository.save(s));
        // Re-point the global Stripe SDK key now that the persisted flag has flipped.
        stripeModeService.applyApiKey();
        log.warn("Stripe mode switched to {}", live ? "LIVE (real charges)" : "TEST");
        return view;
    }

    @Transactional(readOnly = true)
    public AppSettings shippingConfig() {
        return load();
    }

    @Transactional
    public AppSettingsView updateShippingConfig(ShippingConfigRequest req) {
        if (req.standardShippingFee() == null || req.extendedShippingFee() == null
                || req.freeShippingThreshold() == null
                || req.standardShippingFee().signum() < 0
                || req.extendedShippingFee().signum() < 0
                || req.freeShippingThreshold().signum() < 0) {
            throw new AppException(HttpStatus.BAD_REQUEST, "SHIPPING_CONFIG_INVALID");
        }
        AppSettings s = load();
        s.setStandardShippingFee(req.standardShippingFee());
        s.setExtendedShippingFee(req.extendedShippingFee());
        s.setFreeShippingThreshold(req.freeShippingThreshold());
        log.info("shipping config updated — standard: {}, extended: {}, free over: {}",
            req.standardShippingFee(), req.extendedShippingFee(), req.freeShippingThreshold());
        return toView(repository.save(s));
    }

    /** Called when Brevo returns a 429. Auto-disables the relay via a single atomic UPDATE. */
    @Transactional
    public void autoDisable(String reason) {
        repository.autoDisable(reason);
        log.warn("SMTP relay auto-disabled: {}", reason);
    }
}
