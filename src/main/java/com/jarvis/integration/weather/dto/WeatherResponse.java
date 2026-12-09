package com.jarvis.integration.weather.dto;

/**
 * Current weather telemetry retrieved from the backend weather integration.
 */
public record WeatherResponse(
        String location,
        String country,
        double latitude,
        double longitude,
        double temperatureC,
        double feelsLikeC,
        int humidityPercent,
        double windKmh,
        String condition,
        String observedAt,
        String source
) {}
