package com.jarvis.integration.currency.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.jarvis.ai.exception.AIProviderException;
import com.jarvis.common.exception.ResourceNotFoundException;
import com.jarvis.integration.currency.dto.CurrencyConversionResponse;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Locale;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

/**
 * Keyless live currency conversion backed by Frankfurter (European Central Bank reference rates).
 */
@Service
public class FrankfurterCurrencyService implements CurrencyExchangeService {

    private static final String SOURCE_NAME = "Frankfurter (European Central Bank reference rates)";
    private final RestClient restClient;

    public FrankfurterCurrencyService(
            RestClient.Builder restClientBuilder,
            @Value("${app.integrations.currency.frankfurter-base-url:https://api.frankfurter.dev}") String baseUrl
    ) {
        this.restClient = restClientBuilder
                .baseUrl(baseUrl)
                .defaultHeader("User-Agent", "TejasPersonalAssistant/1.0")
                .build();
    }

    @Override
    public CurrencyConversionResponse convert(double amount, String fromCurrency, String toCurrency) {
        if (amount <= 0) {
            throw new IllegalArgumentException("Amount must be greater than zero.");
        }
        String from = normalizeIso3(fromCurrency, "from");
        String to = normalizeIso3(toCurrency, "to");

        if (from.equals(to)) {
            return new CurrencyConversionResponse(
                    amount,
                    from,
                    to,
                    1.0,
                    amount,
                    LocalDate.now().toString(),
                    SOURCE_NAME,
                    Instant.now().toString()
            );
        }

        JsonNode root;
        try {
            root = restClient.get()
                    .uri("/v1/latest?base={from}&symbols={to}", from, to)
                    .retrieve()
                    .body(JsonNode.class);
        } catch (RestClientResponseException ex) {
            if (ex.getStatusCode().value() == 404 || ex.getStatusCode().value() == 422) {
                throw new ResourceNotFoundException("Unsupported currency code pair: " + from + " -> " + to);
            }
            throw new AIProviderException("Currency rate lookup failed (" + ex.getStatusCode().value() + ")", ex);
        } catch (Exception ex) {
            throw new AIProviderException("Currency rate lookup failed: " + ex.getMessage(), ex);
        }

        if (root == null || root.path("rates").path(to).isMissingNode()) {
            throw new ResourceNotFoundException("Exchange rate unavailable for " + from + " -> " + to);
        }

        double rate = root.path("rates").path(to).asDouble();
        String rateDate = root.path("date").asText("");
        double converted = Math.round(amount * rate * 100.0) / 100.0;

        return new CurrencyConversionResponse(
                amount,
                from,
                to,
                rate,
                converted,
                rateDate,
                SOURCE_NAME,
                Instant.now().toString()
        );
    }

    private String normalizeIso3(String code, String label) {
        if (code == null || code.isBlank()) {
            throw new IllegalArgumentException("Currency code '" + label + "' is required (e.g. USD, INR).");
        }
        String cleaned = code.trim().toUpperCase(Locale.ROOT);
        if (!cleaned.matches("^[A-Z]{3}$")) {
            throw new IllegalArgumentException("Currency code '" + label + "' must be a 3-letter ISO code (got: " + code + ")");
        }
        return cleaned;
    }
}
