package com.jarvis.agent.controller;

import com.jarvis.agent.dto.ToolDescriptorResponse;
import com.jarvis.agent.tool.ToolRegistry;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Capability discovery endpoint listing registered tools and their autonomy risk levels.
 */
@RestController
@RequestMapping("/api/v1/tools")
public class ToolController {

    private final ToolRegistry toolRegistry;

    public ToolController(ToolRegistry toolRegistry) {
        this.toolRegistry = toolRegistry;
    }

    @GetMapping
    public ResponseEntity<List<ToolDescriptorResponse>> listTools() {
        return ResponseEntity.ok(toolRegistry.listDescriptors());
    }
}
