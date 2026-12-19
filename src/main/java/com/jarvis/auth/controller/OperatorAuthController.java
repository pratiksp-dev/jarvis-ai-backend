package com.jarvis.auth.controller;

import com.jarvis.auth.dto.AuthLoginRequest;
import com.jarvis.auth.dto.AuthStatusResponse;
import com.jarvis.auth.dto.PasscodeSetupRequest;
import com.jarvis.auth.dto.SessionSummaryResponse;
import com.jarvis.auth.filter.OperatorAuthFilter;
import com.jarvis.auth.service.OperatorAuthService;
import com.jarvis.device.model.DeviceSession;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Operator authentication, passcode bootstrap/rotation, and server-side session management endpoints.
 */
@RestController
@RequestMapping("/api/v1/auth")
public class OperatorAuthController {

    private final OperatorAuthService authService;

    public OperatorAuthController(OperatorAuthService authService) {
        this.authService = authService;
    }

    @GetMapping("/status")
    public ResponseEntity<AuthStatusResponse> getStatus(HttpServletRequest request) {
        DeviceSession session = currentSession(request);
        return ResponseEntity.ok(authService.getStatus(session));
    }

    @PostMapping("/passcode/setup")
    public ResponseEntity<AuthStatusResponse> setupPasscode(
            @Valid @RequestBody PasscodeSetupRequest body,
            HttpServletRequest request
    ) {
        DeviceSession session = currentSession(request);
        return ResponseEntity.ok(authService.setupPasscode(body, session, clientIp(request)));
    }

    @PostMapping("/login")
    public ResponseEntity<AuthStatusResponse> login(
            @Valid @RequestBody AuthLoginRequest body,
            HttpServletRequest request
    ) {
        OperatorAuthService.LoginOutcome outcome = authService.login(body, clientIp(request), isSecureTransport(request));
        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, outcome.sessionCookie().toString())
                .body(outcome.status());
    }

    @PostMapping("/logout")
    public ResponseEntity<AuthStatusResponse> logout(HttpServletRequest request) {
        DeviceSession session = currentSession(request);
        ResponseCookie cleared = authService.logout(session, isSecureTransport(request));
        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, cleared.toString())
                .body(authService.getStatus(null));
    }

    @GetMapping("/sessions")
    public ResponseEntity<List<SessionSummaryResponse>> listSessions(HttpServletRequest request) {
        return ResponseEntity.ok(authService.listSessions(currentSession(request)));
    }

    @PostMapping("/sessions/{sessionId}/revoke")
    public ResponseEntity<SessionSummaryResponse> revokeSession(
            @PathVariable String sessionId,
            HttpServletRequest request
    ) {
        return ResponseEntity.ok(authService.revokeSession(sessionId, currentSession(request)));
    }

    @PostMapping("/sessions/revoke-others")
    public ResponseEntity<Map<String, Object>> revokeOtherSessions(HttpServletRequest request) {
        int revokedCount = authService.revokeOtherSessions(currentSession(request));
        return ResponseEntity.ok(Map.of("revokedCount", revokedCount));
    }

    private DeviceSession currentSession(HttpServletRequest request) {
        Object attr = request.getAttribute(OperatorAuthFilter.SESSION_ATTR);
        return attr instanceof DeviceSession s ? s : null;
    }

    private String clientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            int comma = forwarded.indexOf(',');
            return comma > 0 ? forwarded.substring(0, comma).trim() : forwarded.trim();
        }
        return request.getRemoteAddr();
    }

    private boolean isSecureTransport(HttpServletRequest request) {
        if (request.isSecure()) {
            return true;
        }
        String proto = request.getHeader("X-Forwarded-Proto");
        return proto != null && "https".equalsIgnoreCase(proto.trim());
    }
}
