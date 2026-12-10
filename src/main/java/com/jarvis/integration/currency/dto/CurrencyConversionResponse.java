package com.jarvis.integration.currency.dto;

/**
 * Verified live currency conversion response with rate source and rate date.
 */
public record CurrencyConversionResponse(
        double amount,
        String fromCurrency,
        String toCurrency,
        double exchangeRate,
        double convertedAmount,
        String rateDate,
        String source,
        String retrievedAt
) {}
