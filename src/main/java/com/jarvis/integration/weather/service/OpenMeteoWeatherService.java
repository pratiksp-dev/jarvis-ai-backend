package com.jarvis.integration.weather.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.jarvis.ai.exception.AIProviderException;
import com.jarvis.common.exception.ResourceNotFoundException;
import com.jarvis.integration.location.dto.ResolvedLocation;
import com.jarvis.integration.location.service.LocationService;
import com.jarvis.integration.weather.dto.WeatherResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * Free, keyless current weather adapter backed by Open-Meteo Geocoding and Forecast APIs,
 * delegating coordinate place-name resolution to {@link LocationService}.
 */
@Service
public class OpenMeteoWeatherService implements WeatherService {

    private static final String SOURCE_ID = "open-meteo";

    private final RestClient geocodingClient;
    private final RestClient forecastClient;
    private final LocationService locationService;

    public OpenMeteoWeatherService(
            RestClient.Builder restClientBuilder,
            LocationService locationService,
            @Value("${app.integrations.weather.geocoding-base-url:https://geocoding-api.open-meteo.com}") String geocodingBaseUrl,
            @Value("${app.integrations.weather.forecast-base-url:https://api.open-meteo.com}") String forecastBaseUrl
    ) {
        this.geocodingClient = restClientBuilder.baseUrl(geocodingBaseUrl).build();
        this.forecastClient = restClientBuilder.baseUrl(forecastBaseUrl).build();
        this.locationService = locationService;
    }

    @Override
    public WeatherResponse getCurrentWeather(String location) {
        if (location == null || location.isBlank()) {
            throw new IllegalArgumentException("Weather location is required");
        }
        String trimmed = location.trim();

        JsonNode geoRoot = fetchJson(
                geocodingClient,
                "/v1/search?name={name}&count=1&language=en&format=json",
                trimmed
        );
        JsonNode results = geoRoot != null ? geoRoot.path("results") : null;
        if (results == null || !results.isArray() || results.isEmpty()) {
            throw new ResourceNotFoundException("Weather location not found: " + trimmed);
        }

        JsonNode match = results.get(0);
        String resolvedName = match.path("name").asText(trimmed);
        String country = match.path("country").asText("");
        double latitude = match.path("latitude").asDouble();
        double longitude = match.path("longitude").asDouble();

        return fetchForecast(resolvedName, country, latitude, longitude);
    }

    @Override
    public WeatherResponse getCurrentWeatherByCoordinates(double latitude, double longitude) {
        ResolvedLocation place = locationService.resolveCoordinates(latitude, longitude).orElse(null);
        String resolvedName = (place != null && !place.city().isBlank()) ? place.city() : "Your Current Location";
        String country = place != null ? place.country() : "";
        return fetchForecast(resolvedName, country, latitude, longitude);
    }

    private WeatherResponse fetchForecast(String resolvedName, String country, double latitude, double longitude) {
        JsonNode forecastRoot = fetchJson(
                forecastClient,
                "/v1/forecast?latitude={lat}&longitude={lon}&current=temperature_2m,apparent_temperature,relative_humidity_2m,wind_speed_10m,weather_code&timezone=auto",
                latitude,
                longitude
        );
        JsonNode current = forecastRoot != null ? forecastRoot.path("current") : null;
        if (current == null || current.isMissingNode()) {
            throw new AIProviderException("Weather service returned empty current conditions");
        }

        int weatherCode = current.path("weather_code").asInt(-1);
        return new WeatherResponse(
                resolvedName,
                country,
                latitude,
                longitude,
                current.path("temperature_2m").asDouble(),
                current.path("apparent_temperature").asDouble(),
                current.path("relative_humidity_2m").asInt(),
                current.path("wind_speed_10m").asDouble(),
                describeWmoCode(weatherCode),
                current.path("time").asText(""),
                SOURCE_ID
        );
    }

    private JsonNode fetchJson(RestClient client, String uriTemplate, Object... uriVars) {
        try {
            return client.get()
                    .uri(uriTemplate, uriVars)
                    .retrieve()
                    .body(JsonNode.class);
        } catch (RestClientException ex) {
            throw new AIProviderException("Failed to retrieve weather data", ex);
        }
    }

    static String describeWmoCode(int code) {
        return switch (code) {
            case 0 -> "Clear sky";
            case 1 -> "Mainly clear";
            case 2 -> "Partly cloudy";
            case 3 -> "Overcast";
            case 45, 48 -> "Foggy";
            case 51, 53, 55, 56, 57 -> "Drizzle";
            case 61, 63, 65, 66, 67 -> "Rain";
            case 71, 73, 75, 77 -> "Snow";
            case 80, 81, 82 -> "Rain showers";
            case 85, 86 -> "Snow showers";
            case 95, 96, 99 -> "Thunderstorm";
            default -> "Variable conditions";
        };
    }
}
