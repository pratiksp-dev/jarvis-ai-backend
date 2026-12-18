package com.jarvis.integration.desktop.controller;

import com.jarvis.integration.desktop.dto.CreatePairingRequest;
import com.jarvis.integration.desktop.dto.CreatePairingResponse;
import com.jarvis.integration.desktop.dto.PairingSummaryResponse;
import com.jarvis.integration.desktop.service.AgentPairingService;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Operator endpoints for creating, viewing, and immediately revoking paired Windows companion credentials.
 */
@RestController
@RequestMapping("/api/v1/agent/pairings")
public class AgentPairingController {

    private final AgentPairingService pairingService;

    public AgentPairingController(AgentPairingService pairingService) {
        this.pairingService = pairingService;
    }

    @PostMapping
    public ResponseEntity<CreatePairingResponse> createPairing(
            @Valid @RequestBody(required = false) CreatePairingRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED).body(pairingService.createPairing(request));
    }

    @GetMapping
    public ResponseEntity<List<PairingSummaryResponse>> listPairings() {
        return ResponseEntity.ok(pairingService.listPairings());
    }

    @PostMapping("/{pairingId}/revoke")
    public ResponseEntity<PairingSummaryResponse> revokePairing(@PathVariable String pairingId) {
        return ResponseEntity.ok(pairingService.revokePairing(pairingId));
    }
}
