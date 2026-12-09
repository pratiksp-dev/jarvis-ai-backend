package com.jarvis.integration.weather.service;

import com.jarvis.integration.weather.dto.WeatherResponse;

/**
 * Retrieves current weather telemetry for a city name or device coordinates.
 */
public interface WeatherService {

    WeatherResponse getCurrentWeather(String location);

    WeatherResponse getCurrentWeatherByCoordinates(double latitude, double longitude);
}
