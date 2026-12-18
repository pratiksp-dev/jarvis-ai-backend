package com.jarvis.auth.filter;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jarvis.auth.service.CryptoTokenUtil;
import com.jarvis.auth.service.OperatorAuthService;
import com.jarvis.common.dto.ApiError;
import com.jarvis.device.model.DeviceSession;
import com.jarvis.integration.desktop.service.AgentPairingService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Enforces revocable operator sessions and CSRF validation on protected API endpoints when security is enabled.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 20)
public class OperatorAuthFilter extends OncePerRequestFilter {

    public static final String SESSION_ATTR = "tejas.operatorSession";
    public static final String CSRF_HEADER = "X-CSRF-Token";

    private static final Set<String> STATE_CHANGING_METHODS = Set.of("POST", "PUT", "PATCH", "DELETE");

    private final OperatorAuthService authService;
    private final AgentPairingService agentPairingService;
    private final ObjectMapper objectMapper;

    public OperatorAuthFilter(
            OperatorAuthService authService,
            AgentPairingService agentPairingService,
            ObjectMapper objectMapper
    ) {
        this.authService = authService;
        this.agentPairingService = agentPairingService;
        this.objectMapper = objectMapper;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {
        if (HttpMethod.OPTIONS.matches(request.getMethod())) {
            filterChain.doFilter(request, response);
            return;
        }

        String path = request.getRequestURI();
        if ("/ws/agent".equals(path)) {
            String query = request.getQueryString();
            if (query != null && (query.toLowerCase(Locale.ROOT).contains("secret")
                    || query.toLowerCase(Locale.ROOT).contains("token"))) {
                writeError(response, HttpStatus.UNAUTHORIZED, "Query-string credentials are forbidden.", path);
                return;
            }
            String pairingId = request.getHeader("x-tejas-pairing-id");
            String agentSecret = request.getHeader("x-tejas-agent-secret");
            String deviceUid = request.getHeader("x-tejas-device-uid");
            if (agentPairingService.authenticateConnection(pairingId, agentSecret, deviceUid).isEmpty()) {
                writeError(response, HttpStatus.UNAUTHORIZED, "Invalid or revoked agent pairing credentials.", path);
                return;
            }
            filterChain.doFilter(request, response);
            return;
        }

        DeviceSession session = extractSessionCookie(request);
        if (session != null) {
            request.setAttribute(SESSION_ATTR, session);
        }

        if (path.startsWith("/api/")) {
            response.setHeader("X-Content-Type-Options", "nosniff");
            response.setHeader("X-Frame-Options", "DENY");
            response.setHeader("Referrer-Policy", "no-referrer");
        }

        if (!authService.isSecurityEnabled() || !path.startsWith("/api/")) {
            filterChain.doFilter(request, response);
            return;
        }

        if (isPublicApiEndpoint(path, request.getMethod())) {
            if ("/api/v1/auth/passcode/setup".equals(path) && session != null && !isValidCsrf(request, session)) {
                writeError(response, HttpStatus.FORBIDDEN, "Invalid or missing CSRF token.", path);
                return;
            }
            filterChain.doFilter(request, response);
            return;
        }

        if (session == null) {
            writeError(response, HttpStatus.UNAUTHORIZED, "Authentication required.", path);
            return;
        }

        String method = request.getMethod() != null ? request.getMethod().toUpperCase(Locale.ROOT) : "GET";
        if (STATE_CHANGING_METHODS.contains(method) && !isValidCsrf(request, session)) {
            writeError(response, HttpStatus.FORBIDDEN, "Invalid or missing CSRF token.", path);
            return;
        }

        filterChain.doFilter(request, response);
    }

    private boolean isPublicApiEndpoint(String path, String method) {
        if ("/api/v1/health".equals(path) && HttpMethod.GET.matches(method)) {
            return true;
        }
        if ("/api/v1/auth/status".equals(path) && HttpMethod.GET.matches(method)) {
            return true;
        }
        if ("/api/v1/auth/login".equals(path) && HttpMethod.POST.matches(method)) {
            return true;
        }
        return "/api/v1/auth/passcode/setup".equals(path) && HttpMethod.POST.matches(method);
    }

    private DeviceSession extractSessionCookie(HttpServletRequest request) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) {
            return null;
        }
        for (Cookie cookie : cookies) {
            if (OperatorAuthService.SESSION_COOKIE_NAME.equals(cookie.getName())) {
                return authService.authenticateSessionToken(cookie.getValue()).orElse(null);
            }
        }
        return null;
    }

    private boolean isValidCsrf(HttpServletRequest request, DeviceSession session) {
        String presented = request.getHeader(CSRF_HEADER);
        String expected = session.getCsrfToken();
        return presented != null
                && !presented.isBlank()
                && expected != null
                && !expected.isBlank()
                && CryptoTokenUtil.constantTimeEquals(presented.trim(), expected);
    }

    private void writeError(HttpServletResponse response, HttpStatus status, String message, String path)
            throws IOException {
        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        ApiError error = new ApiError(
                Instant.now(),
                status.value(),
                status.getReasonPhrase(),
                message,
                path,
                List.of()
        );
        objectMapper.writeValue(response.getWriter(), error);
    }
}
