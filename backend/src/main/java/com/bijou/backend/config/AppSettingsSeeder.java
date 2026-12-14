package com.bijou.backend.config;

import java.math.BigDecimal;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import com.bijou.backend.entities.AppSettings;
import com.bijou.backend.repositories.AppSettingsRepository;
import com.bijou.backend.services.AppSettingsService;

import lombok.RequiredArgsConstructor;

@Component
@Order(6)
@RequiredArgsConstructor
public class AppSettingsSeeder implements ApplicationRunner {

    private final AppSettingsRepository appSettingsRepository;

    @Override
    public void run(ApplicationArguments args) {
        if (appSettingsRepository.count() > 0) return;
        appSettingsRepository.save(AppSettings.builder()
            .id(1L)
            .smtpRelayEnabled(true)
            // Placeholder CAD amounts: the client sets the real ones in the admin panel.
            .standardShippingFee(new BigDecimal("15"))
            .extendedShippingFee(new BigDecimal("35"))
            .freeShippingThreshold(new BigDecimal("150"))
            // Off until the client confirms they are registered (small-supplier rule).
            .gstHstRegistered(false)
            .qstRegistered(false)
            .contactEmail(AppSettingsService.DEFAULT_CONTACT_EMAIL)
            .build());
    }
}
