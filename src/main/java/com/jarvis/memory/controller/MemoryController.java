package com.jarvis.memory.controller;

import com.jarvis.memory.dto.CreateMemoryRequest;
import com.jarvis.memory.dto.MemoryResponse;
import com.jarvis.memory.dto.UpdateMemoryRequest;
import com.jarvis.memory.model.MemoryCategory;
import com.jarvis.memory.service.MemoryService;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST endpoints for owner-isolated persistent memory CRUD operations.
 */
@RestController
@RequestMapping("/api/v1/memories")
public class MemoryController {

    private final MemoryService memoryService;

    public MemoryController(MemoryService memoryService) {
        this.memoryService = memoryService;
    }

    @GetMapping
    public ResponseEntity<List<MemoryResponse>> listMemories(
            @RequestParam(required = false) String ownerKey,
            @RequestParam(required = false) MemoryCategory category,
            @RequestParam(required = false) String q
    ) {
        return ResponseEntity.ok(memoryService.listMemories(ownerKey, category, q));
    }

    @PostMapping
    public ResponseEntity<MemoryResponse> createMemory(@Valid @RequestBody CreateMemoryRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(memoryService.createMemory(request));
    }

    @PutMapping("/{id}")
    public ResponseEntity<MemoryResponse> updateMemory(
            @PathVariable Long id,
            @Valid @RequestBody UpdateMemoryRequest request
    ) {
        return ResponseEntity.ok(memoryService.updateMemory(id, request));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteMemory(
            @PathVariable Long id,
            @RequestParam(required = false) String ownerKey
    ) {
        memoryService.deleteMemory(id, ownerKey);
        return ResponseEntity.noContent().build();
    }
}
