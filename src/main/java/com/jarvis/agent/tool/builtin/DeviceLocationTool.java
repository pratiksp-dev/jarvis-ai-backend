package com.jarvis.agent.tool.builtin;

import com.jarvis.agent.model.ToolRiskLevel;
import com.jarvis.agent.tool.AgentTool;
import com.jarvis.agent.tool.ToolContext;
import com.jarvis.agent.tool.ToolExecutionResult;
import com.jarvis.integration.location.dto.ResolvedLocation;
import com.jarvis.integration.location.service.LocationService;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * Resolves the active device's GPS coordinates into a human-readable area/city/state/country.
 */
@Component
public class DeviceLocationTool implements AgentTool {

    private final LocationService locationService;

    public DeviceLocationTool(LocationService locationService) {
        this.locationService = locationService;
    }

    @Override
    public String name() {
        return "get_current_location";
    }

    @Override
    public String description() {
        return "Resolve the user's current GPS coordinates into city, area, state, and country.";
    }

    @Override
    public Map<String, Object> parametersSchema() {
        return Map.of("type", "object", "properties", Map.of());
    }

    @Override
    public ToolRiskLevel riskLevel() {
        return ToolRiskLevel.LOW_REVERSIBLE;
    }

    @Override
    public ToolExecutionResult execute(ToolContext context, Map<String, Object> arguments) {
        if (context.latitude() == null || context.longitude() == null) {
            return ToolExecutionResult.failed("Device GPS permission is not available.");
        }
        Optional<ResolvedLocation> resolved = locationService.resolveCoordinates(context.latitude(), context.longitude());
        if (resolved.isEmpty()) {
            return ToolExecutionResult.failed("Reverse location lookup is temporarily unavailable.");
        }
        ResolvedLocation loc = resolved.get();
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("area", loc.area());
        data.put("city", loc.city());
        data.put("state", loc.state());
        data.put("country", loc.country());
        data.put("formatted", loc.formatted());
        return ToolExecutionResult.verifiedSuccess("Current location: " + loc.formatted(), data);
    }
}
