package com.jarvis.agent.tool.builtin;

import com.jarvis.agent.model.ToolRiskLevel;
import com.jarvis.agent.tool.AgentTool;
import com.jarvis.agent.tool.ToolContext;
import com.jarvis.agent.tool.ToolExecutionResult;
import com.jarvis.integration.currency.dto.CurrencyConversionResponse;
import com.jarvis.integration.currency.service.CurrencyExchangeService;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * Converts amounts between ISO-3 currencies using {@link CurrencyExchangeService}.
 */
@Component
public class CurrencyTool implements AgentTool {

    private final CurrencyExchangeService currencyService;

    public CurrencyTool(CurrencyExchangeService currencyService) {
        this.currencyService = currencyService;
    }

    @Override
    public String name() {
        return "convert_currency";
    }

    @Override
    public String description() {
        return "Convert an amount from one 3-letter ISO currency code to another (e.g. USD to INR, EUR to USD) with rate source and date.";
    }

    @Override
    public Map<String, Object> parametersSchema() {
        return Map.of(
                "type", "object",
                "properties", Map.of(
                        "amount", Map.of("type", "number", "description", "Numeric amount to convert (defaults to 1)."),
                        "fromCurrency", Map.of("type", "string", "description", "3-letter source ISO currency code (e.g. USD)."),
                        "toCurrency", Map.of("type", "string", "description", "3-letter target ISO currency code (e.g. INR).")
                ),
                "required", List.of("fromCurrency", "toCurrency")
        );
    }

    @Override
    public ToolRiskLevel riskLevel() {
        return ToolRiskLevel.LOW_REVERSIBLE;
    }

    @Override
    public ToolExecutionResult execute(ToolContext context, Map<String, Object> arguments) {
        double amount = 1.0;
        if (arguments != null && arguments.get("amount") instanceof Number n) {
            amount = n.doubleValue();
        } else if (arguments != null && arguments.get("amount") != null) {
            try {
                amount = Double.parseDouble(String.valueOf(arguments.get("amount")).trim());
            } catch (NumberFormatException ignored) {
                return ToolExecutionResult.failed("Numeric amount is required.");
            }
        }
        String from = arguments != null && arguments.get("fromCurrency") != null
                ? String.valueOf(arguments.get("fromCurrency")).trim()
                : "";
        String to = arguments != null && arguments.get("toCurrency") != null
                ? String.valueOf(arguments.get("toCurrency")).trim()
                : "";

        try {
            CurrencyConversionResponse conv = currencyService.convert(amount, from, to);
            return ToolExecutionResult.verifiedSuccess(
                    "%.2f %s = %.2f %s (rate %.4f on %s via %s)."
                            .formatted(conv.amount(), conv.fromCurrency(), conv.convertedAmount(),
                                    conv.toCurrency(), conv.exchangeRate(), conv.rateDate(), conv.source()),
                    Map.of(
                            "amount", conv.amount(),
                            "fromCurrency", conv.fromCurrency(),
                            "toCurrency", conv.toCurrency(),
                            "exchangeRate", conv.exchangeRate(),
                            "convertedAmount", conv.convertedAmount(),
                            "rateDate", conv.rateDate(),
                            "source", conv.source(),
                            "retrievedAt", conv.retrievedAt()
                    )
            );
        } catch (Exception ex) {
            return ToolExecutionResult.failed("Currency conversion failed: " + ex.getMessage());
        }
    }
}
