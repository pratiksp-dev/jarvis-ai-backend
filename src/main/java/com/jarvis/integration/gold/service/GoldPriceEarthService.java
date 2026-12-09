package com.jarvis.integration.gold.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.jarvis.ai.exception.AIProviderException;
import com.jarvis.common.exception.ResourceNotFoundException;
import com.jarvis.integration.gold.dto.GoldPriceResponse;
import java.util.Locale;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

/**
 * Free, keyless gold price adapter backed by GoldPrice.Earth.
 */
@Service
public class GoldPriceEarthService implements GoldPriceService {

    private static final String SOURCE_NAME = "GoldPrice.Earth";
    private static final Map<String, String> COUNTRY_ALIASES = Map.ofEntries(
            Map.entry("india", "IND"),
            Map.entry("in", "IND"),
            Map.entry("ind", "IND"),
            Map.entry("usa", "USA"),
            Map.entry("us", "USA"),
            Map.entry("united states", "USA"),
            Map.entry("america", "USA"),
            Map.entry("uae", "ARE"),
            Map.entry("dubai", "ARE"),
            Map.entry("uk", "GBR"),
            Map.entry("united kingdom", "GBR"),
            Map.entry("singapore", "SGP"),
            Map.entry("australia", "AUS"),
            Map.entry("canada", "CAN")
    );

    private final RestClient restClient;

    public GoldPriceEarthService(
            RestClient.Builder restClientBuilder,
            @Value("${app.integrations.gold.base-url:https://goldprice.earth}") String baseUrl
    ) {
        this.restClient = restClientBuilder.baseUrl(baseUrl).build();
    }

    @Override
    public GoldPriceResponse getGoldPrice(String countryOrCode) {
        String resolvedCode = normalizeCountryCode(countryOrCode);
        try {
            JsonNode root = restClient.get()
                    .uri("/api/price/{country}", resolvedCode)
                    .retrieve()
                    .body(JsonNode.class);

            if (root == null || root.path("per_gram_24k").isMissingNode()) {
                throw new AIProviderException("GoldPrice.Earth returned an unexpected payload");
            }

            double gram24kSpot = root.path("per_gram_24k").path("spot").asDouble();
            double gram24kMarket = root.path("per_gram_24k").path("market").asDouble();
            double gram22kMarket = root.path("per_gram_22k_market").asDouble();
            double usdOzSpot = root.path("usd_per_oz").path("spot").asDouble();

            return new GoldPriceResponse(
                    root.path("country").asText(resolvedCode),
                    root.path("iso3").asText(resolvedCode),
                    root.path("currency").asText("INR"),
                    round2(gram24kSpot),
                    round2(gram24kMarket),
                    round2(gram24kMarket * 10.0),
                    round2(gram22kMarket),
                    round2(gram22kMarket * 10.0),
                    round2(usdOzSpot),
                    root.path("fx_per_usd").asDouble(),
                    root.path("updated").asText(""),
                    SOURCE_NAME
            );
        } catch (RestClientResponseException ex) {
            if (ex.getStatusCode().value() == 404) {
                throw new ResourceNotFoundException("Gold price data not found for: " + resolvedCode);
            }
            throw new AIProviderException("Gold price service returned status " + ex.getStatusCode().value(), ex);
        } catch (RestClientException ex) {
            throw new AIProviderException("Failed to reach GoldPrice.Earth", ex);
        }
    }

    private String normalizeCountryCode(String input) {
        if (input == null || input.isBlank() || "DEFAULT".equalsIgnoreCase(input.trim())) {
            return "IND";
        }
        String key = input.trim().toLowerCase(Locale.ROOT);
        if (COUNTRY_ALIASES.containsKey(key)) {
            return COUNTRY_ALIASES.get(key);
        }
        return input.trim();
    }

    private double round2(double value) {
        return Math.round(value * 100.0) / 100.0;
    }
}
