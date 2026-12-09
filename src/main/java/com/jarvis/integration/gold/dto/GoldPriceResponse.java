package com.jarvis.integration.gold.dto;

/**
 * Current gold price telemetry retrieved from GoldPrice.Earth.
 */
public record GoldPriceResponse(
        String country,
        String iso3,
        String currency,
        double perGram24kSpot,
        double perGram24kMarket,
        double per10Grams24kMarket,
        double perGram22kMarket,
        double per10Grams22kMarket,
        double usdPerOzSpot,
        double fxPerUsd,
        String updatedAt,
        String source
) {}
