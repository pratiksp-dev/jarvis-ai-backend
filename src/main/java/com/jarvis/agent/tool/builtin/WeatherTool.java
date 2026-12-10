package com.jarvis.agent.tool.builtin;

import com.jarvis.agent.model.ToolRiskLevel;
import com.jarvis.agent.tool.AgentTool;
import com.jarvis.agent.tool.ToolContext;
import com.jarvis.agent.tool.ToolExecutionResult;
import com.jarvis.integration.weather.dto.WeatherResponse;
import com.jarvis.integration.weather.service.WeatherService;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * Structured tool retrieving live weather by city name or current device GPS coordinates.
 */
@Component
public class WeatherTool implements AgentTool {

    private final WeatherService weatherService;

    public WeatherTool(WeatherService weatherService) {
        this.weatherService = weatherService;
    }

    @Override
    public String name() {
        return "get_weather";
    }

    @Override
    public String description() {
        return "Get live current weather conditions. Pass 'city' in English if the user named a city (e.g. New York), or omit 'city' to use the device's current GPS coordinates.";
    }

    @Override
    public Map<String, Object> parametersSchema() {
        return Map.of(
                "type", "object",
                "properties", Map.of(
                        "city", Map.of(
                                "type", "string",
                                "description", "Optional city name in English. Omit for the user's current device location."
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
        String city = arguments != null && arguments.get("city") != null
                ? String.valueOf(arguments.get("city")).trim()
                : "";

        try {
            WeatherResponse w;
            if (!city.isBlank() && !"CURRENT".equalsIgnoreCase(city)) {
                w = weatherService.getCurrentWeather(city);
            } else {
                if (context.latitude() == null || context.longitude() == null) {
                    return ToolExecutionResult.failed(
                            "Device GPS coordinates are unavailable; ask the user for a city name or browser location permission."
                    );
                }
                w = weatherService.getCurrentWeatherByCoordinates(context.latitude(), context.longitude());
            }

            Map<String, Object> data = new LinkedHashMap<>();
            data.put("location", w.location());
            data.put("country", w.country());
            data.put("temperatureC", w.temperatureC());
            data.put("feelsLikeC", w.feelsLikeC());
            data.put("humidityPercent", w.humidityPercent());
            data.put("windKmh", w.windKmh());
            data.put("condition", w.condition());
            data.put("observedAt", w.observedAt());
            data.put("source", w.source());

            String summary = "%s (%s): %.1f°C (feels like %.1f°C), %s, humidity %d%%, wind %.1f km/h."
                    .formatted(w.location(), w.country(), w.temperatureC(), w.feelsLikeC(), w.condition(), w.humidityPercent(), w.windKmh());
            return ToolExecutionResult.verifiedSuccess(summary, data);
        } catch (Exception ex) {
            return ToolExecutionResult.failed("Weather lookup failed: " + ex.getMessage());
        }
    }
}
