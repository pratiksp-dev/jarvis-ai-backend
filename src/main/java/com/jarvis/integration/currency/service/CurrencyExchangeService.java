package com.jarvis.integration.currency.service;

import com.jarvis.integration.currency.dto.CurrencyConversionResponse;

/**
 * Provider-independent currency conversion capability.
 */
public interface CurrencyExchangeService {
    CurrencyConversionResponse convert(double amount, String fromCurrency, String toCurrency);
}
