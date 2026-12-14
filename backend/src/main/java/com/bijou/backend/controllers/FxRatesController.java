package com.bijou.backend.controllers;

import java.util.Map;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.RestTemplate;


import lombok.extern.slf4j.Slf4j;

@RestController
@Slf4j
public class FxRatesController {

    // Prices are stored in CAD; USD and MXN are display-only conversions.
    private static final String FRANKFURTER_URL = "https://api.frankfurter.app/latest?from=CAD&to=USD,MXN";
    private static final Map<String, Double> FALLBACK = Map.of("CAD", 1.0, "USD", 0.72, "MXN", 13.0);

    @GetMapping("/public/fx-rates")
    public ResponseEntity<Map<String, Double>> getRates() {
        try {
            RestTemplate rest = new RestTemplate();
            @SuppressWarnings("unchecked")
            Map<String, Object> body = rest.getForObject(FRANKFURTER_URL, Map.class);
            if (body == null || !body.containsKey("rates")) {
                return ResponseEntity.ok(FALLBACK);
            }
            @SuppressWarnings("unchecked")
            Map<String, Double> rates = (Map<String, Double>) body.get("rates");
            rates.put("CAD", 1.0);
            return ResponseEntity.ok(rates);
        } catch (Exception e) {
            log.warn("failed to fetch fx rates from frankfurter, using fallback: {}", e.getMessage());
            return ResponseEntity.ok(FALLBACK);
        }
    }
}
