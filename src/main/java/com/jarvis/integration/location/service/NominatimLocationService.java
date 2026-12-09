package com.jarvis.integration.location.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.jarvis.integration.location.dto.ResolvedLocation;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

/**
 * Reverse-geocodes device coordinates using OpenStreetMap Nominatim with short-lived caching.
 */
@Service
public class NominatimLocationService implements LocationService {

    private static final int MAX_CACHE_ENTRIES = 64;

    private final RestClient reverseClient;
    private final Map<String, ResolvedLocation> cache = new ConcurrentHashMap<>();

    public NominatimLocationService(
            RestClient.Builder restClientBuilder,
            @Value("${app.integrations.weather.reverse-base-url:https://nominatim.openstreetmap.org}") String reverseBaseUrl
    ) {
        this.reverseClient = restClientBuilder
                .baseUrl(reverseBaseUrl)
                .defaultHeader("User-Agent", "JarvisPersonalAssistant/1.0")
                .build();
    }

    @Override
    public Optional<ResolvedLocation> resolveCoordinates(double latitude, double longitude) {
        String cacheKey = String.format(Locale.ROOT, "%.3f,%.3f", latitude, longitude);
        ResolvedLocation cached = cache.get(cacheKey);
        if (cached != null) {
            return Optional.of(cached);
        }

        try {
            JsonNode rev = reverseClient.get()
                    .uri("/reverse?lat={lat}&lon={lon}&format=json", latitude, longitude)
                    .retrieve()
                    .body(JsonNode.class);

            if (rev == null || rev.path("address").isMissingNode()) {
                return Optional.empty();
            }

            JsonNode address = rev.path("address");
            String area = firstNonBlank(
                    address.path("suburb").asText(""),
                    address.path("neighbourhood").asText(""),
                    address.path("quarter").asText("")
            );
            String city = firstNonBlank(
                    address.path("city").asText(""),
                    address.path("town").asText(""),
                    address.path("village").asText(""),
                    address.path("county").asText("")
            );
            String state = address.path("state").asText("").trim();
            String country = address.path("country").asText("").trim();

            List<String> parts = new ArrayList<>();
            if (!area.isBlank() && !area.equalsIgnoreCase(city)) parts.add(area);
            if (!city.isBlank()) parts.add(city);
            if (!state.isBlank() && !state.equalsIgnoreCase(city)) parts.add(state);
            if (!country.isBlank()) parts.add(country);

            if (parts.isEmpty()) {
                return Optional.empty();
            }

            ResolvedLocation resolved = new ResolvedLocation(
                    area,
                    city.isBlank() ? state : city,
                    state,
                    country,
                    String.join(", ", parts)
            );
            if (cache.size() >= MAX_CACHE_ENTRIES) {
                cache.clear();
            }
            cache.put(cacheKey, resolved);
            return Optional.of(resolved);
        } catch (Exception ignored) {
            return Optional.empty();
        }
    }

    private String firstNonBlank(String... candidates) {
        for (String candidate : candidates) {
            if (candidate != null && !candidate.isBlank()) {
                return candidate.trim();
            }
        }
        return "";
    }
}
