package com.jarvis.agent.controller;

import com.jarvis.agent.dto.ApprovalDecisionRequest;
import com.jarvis.agent.dto.ApprovalRequestResponse;
import com.jarvis.agent.service.ApprovalService;
import com.jarvis.auth.filter.OperatorAuthFilter;
import com.jarvis.device.model.DeviceSession;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST endpoints for listing and deciding explicit human-in-the-loop tool approvals.
 */
@RestController
@RequestMapping("/api/v1/approvals")
public class ApprovalController {

    private final ApprovalService approvalService;

    public ApprovalController(ApprovalService approvalService) {
        this.approvalService = approvalService;
    }

    @GetMapping("/pending")
    public ResponseEntity<List<ApprovalRequestResponse>> listPending() {
        return ResponseEntity.ok(approvalService.listPending());
    }

    @PostMapping("/{id}/approve")
    public ResponseEntity<ApprovalRequestResponse> approve(
            @PathVariable Long id,
            @Valid @RequestBody(required = false) ApprovalDecisionRequest request,
            HttpServletRequest httpRequest
    ) {
        String deviceUid = resolveEffectiveDeviceUid(request, httpRequest);
        return ResponseEntity.ok(approvalService.approve(id, deviceUid));
    }

    @PostMapping("/{id}/deny")
    public ResponseEntity<ApprovalRequestResponse> deny(
            @PathVariable Long id,
            @Valid @RequestBody(required = false) ApprovalDecisionRequest request,
            HttpServletRequest httpRequest
    ) {
        String deviceUid = resolveEffectiveDeviceUid(request, httpRequest);
        return ResponseEntity.ok(approvalService.deny(id, deviceUid));
    }

    private String resolveEffectiveDeviceUid(ApprovalDecisionRequest request, HttpServletRequest httpRequest) {
        Object attr = httpRequest.getAttribute(OperatorAuthFilter.SESSION_ATTR);
        if (attr instanceof DeviceSession session && session.getDevice() != null) {
            return session.getDevice().getDeviceUid();
        }
        return request != null ? request.deviceUid() : null;
    }
}
