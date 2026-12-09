package com.jarvis.integration.gold.service;

import com.jarvis.integration.gold.dto.GoldPriceResponse;

/**
 * Retrieves live gold prices for a requested country or default market.
 */
public interface GoldPriceService {

    GoldPriceResponse getGoldPrice(String countryOrCode);
}
