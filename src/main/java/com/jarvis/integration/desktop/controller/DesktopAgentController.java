package com.jarvis.integration.desktop.controller;

import com.jarvis.integration.desktop.service.WindowsAgentClient;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Exposes loopback Windows companion availability and active screen-inspection transparency state.
 */
@RestController
@RequestMapping("/api/v1/agent/status")
public class DesktopAgentController {

    private final WindowsAgentClient windowsAgentClient;

    public DesktopAgentController(WindowsAgentClient windowsAgentClient) {
        this.windowsAgentClient = windowsAgentClient;
    }

    @GetMapping
    public ResponseEntity<Map<String, Object>> getStatus() {
        return ResponseEntity.ok(Map.of(
                "agentReachable", windowsAgentClient.isReachable(),
                "screenInspecting", windowsAgentClient.isScreenInspecting(),
                "loopbackOnly", true
        ));
    }
}
