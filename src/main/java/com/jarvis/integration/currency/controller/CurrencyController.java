package com.jarvis.integration.currency.controller;

import com.jarvis.integration.currency.dto.CurrencyConversionResponse;
import com.jarvis.integration.currency.service.CurrencyExchangeService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/integrations/currency")
public class CurrencyController {

    private final CurrencyExchangeService currencyService;

    public CurrencyController(CurrencyExchangeService currencyService) {
        this.currencyService = currencyService;
    }

    @GetMapping
    public ResponseEntity<CurrencyConversionResponse> convert(
            @RequestParam(defaultValue = "1") double amount,
            @RequestParam String from,
            @RequestParam String to
    ) {
        return ResponseEntity.ok(currencyService.convert(amount, from, to));
    }
}
