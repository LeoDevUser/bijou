package com.bijou.backend.config;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import com.bijou.backend.entities.ThemeConfig;
import com.bijou.backend.repositories.ThemeConfigRepository;

import lombok.RequiredArgsConstructor;

@Component
@Order(5)
@RequiredArgsConstructor
public class ThemeConfigSeeder implements ApplicationRunner {

    private final ThemeConfigRepository themeConfigRepository;

    @Override
    public void run(ApplicationArguments args) {
        if (themeConfigRepository.count() > 0) return;
        themeConfigRepository.save(ThemeConfig.builder()
            .id(1L)
            .navbarBg("#FCF7F6")
            .navbarText("#3D2A30")
            .navbarTextSelected("#C9A96E")
            .navbarTextInactive("#76606A")
            .announcementBg("#F2D5D8")
            .announcementText("#3D2A30")
            .siteBg("#FCF7F6")
            .siteText("#3D2A30")
            .cardText("#3D2A30")
            .cardButtonBg("#3D2A30")
            .cardButtonText("#FFFFFF")
            .navbarSeparator("#EEDFDD")
            .siteTextMuted("#76606A")
            .siteTextAccent("#C9A96E")
            .siteSeparator("#EEDFDD")
            .build());
    }
}
