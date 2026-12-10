package com.jarvis.agent.tool.builtin;

import com.jarvis.agent.model.ToolRiskLevel;
import com.jarvis.agent.tool.AgentTool;
import com.jarvis.agent.tool.ToolContext;
import com.jarvis.agent.tool.ToolExecutionResult;
import com.jarvis.integration.gold.dto.GoldPriceResponse;
import com.jarvis.integration.gold.service.GoldPriceService;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * Structured tool retrieving live 24K/22K gold prices from GoldPrice.Earth.
 */
@Component
public class GoldPriceTool implements AgentTool {

    private final GoldPriceService goldPriceService;

    public GoldPriceTool(GoldPriceService goldPriceService) {
        this.goldPriceService = goldPriceService;
    }

    @Override
    public String name() {
        return "get_gold_price";
    }

    @Override
    public String description() {
        return "Get live 24K and 22K gold market rates for a country (ISO-3 code such as IND or USA; defaults to IND).";
    }

    @Override
    public Map<String, Object> parametersSchema() {
        return Map.of(
                "type", "object",
                "properties", Map.of(
                        "country", Map.of(
                                "type", "string",
                                "description", "Country name or ISO-3 code (e.g. IND, USA, ARE). Defaults to IND."
                        )
                )
        );
    }

    @Override
    public ToolRiskLevel riskLevel() {
        return ToolRiskLevel.LOW_REVERSIBLE;
    }

    @Override
    public ToolExecutionResult execute(ToolContext context, Map<String, Object> arguments) {
        String country = arguments != null && arguments.get("country") != null
                ? String.valueOf(arguments.get("country")).trim()
                : "IND";
        if (country.isBlank()) {
            country = "IND";
        }
        try {
            GoldPriceResponse g = goldPriceService.getGoldPrice(country);
            Map<String, Object> data = new LinkedHashMap<>();
            data.put("country", g.country());
            data.put("iso3", g.iso3());
            data.put("currency", g.currency());
            data.put("perGram24kMarket", g.perGram24kMarket());
            data.put("per10Grams24kMarket", g.per10Grams24kMarket());
            data.put("perGram22kMarket", g.perGram22kMarket());
            data.put("per10Grams22kMarket", g.per10Grams22kMarket());
            data.put("perGram24kSpot", g.perGram24kSpot());
            data.put("updatedAt", g.updatedAt());
            data.put("source", g.source());

            String summary = "Gold in %s (%s): 24K %.2f %s/g (%.2f %s/10g), 22K %.2f %s/g (%.2f %s/10g)."
                    .formatted(g.country(), g.currency(), g.perGram24kMarket(), g.currency(),
                            g.per10Grams24kMarket(), g.currency(), g.perGram22kMarket(), g.currency(),
                            g.per10Grams22kMarket(), g.currency());
            return ToolExecutionResult.verifiedSuccess(summary, data);
        } catch (Exception ex) {
            return ToolExecutionResult.failed("Gold price lookup failed: " + ex.getMessage());
        }
    }
}
