package com.jarvis.integration.gold.controller;

import com.jarvis.integration.gold.dto.GoldPriceResponse;
import com.jarvis.integration.gold.service.GoldPriceService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST endpoint exposing live gold price telemetry via GoldPrice.Earth.
 */
@RestController
@RequestMapping("/api/v1/integrations/gold")
public class GoldPriceController {

    private final GoldPriceService goldPriceService;

    public GoldPriceController(GoldPriceService goldPriceService) {
        this.goldPriceService = goldPriceService;
    }

    @GetMapping
    public ResponseEntity<GoldPriceResponse> getGoldPrice(
            @RequestParam(defaultValue = "IND") String country
    ) {
        return ResponseEntity.ok(goldPriceService.getGoldPrice(country));
    }
}
