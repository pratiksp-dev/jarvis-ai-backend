package com.jarvis.integration.weather.controller;

import com.jarvis.integration.weather.dto.WeatherResponse;
import com.jarvis.integration.weather.service.WeatherService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST endpoint exposing live current weather by city name or device coordinates.
 */
@RestController
@RequestMapping("/api/v1/integrations/weather")
public class WeatherController {

    private final WeatherService weatherService;

    public WeatherController(WeatherService weatherService) {
        this.weatherService = weatherService;
    }

    @GetMapping
    public ResponseEntity<WeatherResponse> getCurrentWeather(
            @RequestParam(required = false) String location,
            @RequestParam(required = false) Double lat,
            @RequestParam(required = false) Double lon
    ) {
        if (location != null && !location.isBlank()) {
            return ResponseEntity.ok(weatherService.getCurrentWeather(location.trim()));
        }
        if (lat != null && lon != null) {
            return ResponseEntity.ok(weatherService.getCurrentWeatherByCoordinates(lat, lon));
        }
        throw new IllegalArgumentException(
                "Provide either a location query parameter or lat & lon coordinates"
        );
    }
}
