package com.bijou.backend.controllers;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import com.bijou.backend.services.AppSettingsService;
import com.bijou.backend.services.AppSettingsToggleRequest;
import com.bijou.backend.services.AppSettingsView;
import com.bijou.backend.services.BrevoEmailService;
import com.bijou.backend.services.BrevoQuotaView;
import com.bijou.backend.services.ContactEmailRequest;
import com.bijou.backend.services.PublicSettingsView;
import com.bijou.backend.services.ShippingConfigRequest;

import lombok.RequiredArgsConstructor;

@RestController
@RequiredArgsConstructor
public class AppSettingsController {

    private final AppSettingsService appSettingsService;
    private final BrevoEmailService brevoEmailService;

    @Value("${ADMIN_PAGE}")
    private String adminPage;

    /** Public so the storefront can quote the live shipping fees before login. */
    @GetMapping("/public/settings")
    public ResponseEntity<PublicSettingsView> getPublic() {
        return ResponseEntity.ok(appSettingsService.getPublic());
    }

    @GetMapping("/${ADMIN_PAGE}/settings")
    public ResponseEntity<AppSettingsView> get() {
        return ResponseEntity.ok(appSettingsService.get());
    }

    @PatchMapping("/${ADMIN_PAGE}/settings/relay")
    public ResponseEntity<AppSettingsView> toggleRelay(@RequestBody AppSettingsToggleRequest req) {
        return ResponseEntity.ok(appSettingsService.setRelayEnabled(req.enabled()));
    }

    @PatchMapping("/${ADMIN_PAGE}/settings/gst-hst")
    public ResponseEntity<AppSettingsView> toggleGstHst(@RequestBody AppSettingsToggleRequest req) {
        return ResponseEntity.ok(appSettingsService.setGstHstRegistered(req.enabled()));
    }

    @PatchMapping("/${ADMIN_PAGE}/settings/qst")
    public ResponseEntity<AppSettingsView> toggleQst(@RequestBody AppSettingsToggleRequest req) {
        return ResponseEntity.ok(appSettingsService.setQstRegistered(req.enabled()));
    }

    @PatchMapping("/${ADMIN_PAGE}/settings/contact-email")
    public ResponseEntity<AppSettingsView> updateContactEmail(@RequestBody ContactEmailRequest req) {
        return ResponseEntity.ok(appSettingsService.setContactEmail(req.contactEmail()));
    }

    @PatchMapping("/${ADMIN_PAGE}/settings/stripe-mode")
    public ResponseEntity<AppSettingsView> toggleStripeMode(@RequestBody AppSettingsToggleRequest req) {
        // enabled == live mode
        return ResponseEntity.ok(appSettingsService.setStripeLiveMode(req.enabled()));
    }

    @PatchMapping("/${ADMIN_PAGE}/settings/shipping")
    public ResponseEntity<AppSettingsView> updateShipping(@RequestBody ShippingConfigRequest req) {
        return ResponseEntity.ok(appSettingsService.updateShippingConfig(req));
    }

    @GetMapping("/${ADMIN_PAGE}/settings/brevo-quota")
    public ResponseEntity<BrevoQuotaView> getBrevoQuota() {
        BrevoQuotaView quota = brevoEmailService.fetchDailyQuota();
        return quota != null ? ResponseEntity.ok(quota) : ResponseEntity.status(502).build();
    }
}
