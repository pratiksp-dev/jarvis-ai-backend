package com.jarvis.integration.desktop.controller;

import com.jarvis.agent.tool.ToolContext;
import com.jarvis.auth.filter.OperatorAuthFilter;
import com.jarvis.device.model.DeviceSession;
import com.jarvis.integration.desktop.service.WindowsAgentClient;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Exposes Windows companion availability, relay/loopback mode, pairing state, and screen-inspection transparency.
 */
@RestController
@RequestMapping("/api/v1/agent/status")
public class DesktopAgentController {

    private final WindowsAgentClient windowsAgentClient;

    public DesktopAgentController(WindowsAgentClient windowsAgentClient) {
        this.windowsAgentClient = windowsAgentClient;
    }

    @GetMapping
    public ResponseEntity<Map<String, Object>> getStatus(
            @RequestHeader(value = "X-Device-Uid", required = false) String headerDeviceUid,
            @RequestParam(value = "capability", required = false) String capability,
            HttpServletRequest request
    ) {
        Object attr = request.getAttribute(OperatorAuthFilter.SESSION_ATTR);
        String effectiveUid = (attr instanceof DeviceSession s && s.getDevice() != null)
                ? s.getDevice().getDeviceUid()
                : headerDeviceUid;
        ToolContext ctx = new ToolContext(null, null, effectiveUid, null, null, null, null);
        return ResponseEntity.ok(windowsAgentClient.getDiagnosticStatus(ctx, capability));
    }
}
