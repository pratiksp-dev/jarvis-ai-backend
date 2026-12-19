package com.jarvis.auth.service;

import com.jarvis.auth.dto.AuthLoginRequest;
import com.jarvis.auth.dto.AuthStatusResponse;
import com.jarvis.auth.dto.PasscodeSetupRequest;
import com.jarvis.auth.dto.SessionSummaryResponse;
import com.jarvis.auth.exception.AuthRateLimitException;
import com.jarvis.auth.exception.ForbiddenException;
import com.jarvis.auth.exception.UnauthorizedException;
import com.jarvis.common.config.AppProperties;
import com.jarvis.common.exception.ResourceNotFoundException;
import com.jarvis.device.model.Device;
import com.jarvis.device.model.DeviceSession;
import com.jarvis.device.model.DeviceType;
import com.jarvis.device.repository.DeviceRepository;
import com.jarvis.device.repository.DeviceSessionRepository;
import com.jarvis.device.service.DeviceService;
import com.jarvis.device.dto.DeviceRegistrationRequest;
import com.jarvis.settings.model.AssistantSettings;
import com.jarvis.settings.repository.AssistantSettingsRepository;
import jakarta.annotation.PostConstruct;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseCookie;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Handles operator passcode hashing/verification, rate-limited lockout, revocable server-side sessions,
 * HttpOnly session cookies, and session CSRF verification.
 */
@Service
public class OperatorAuthService {

    public static final String SESSION_COOKIE_NAME = "TEJAS_SESSION";

    private final AssistantSettingsRepository settingsRepository;
    private final DeviceRepository deviceRepository;
    private final DeviceSessionRepository sessionRepository;
    private final DeviceService deviceService;
    private final AuthRateLimiter authRateLimiter;
    private final AppProperties appProperties;
    private final TransactionTemplate transactionTemplate;
    private final PasswordEncoder passwordEncoder = new BCryptPasswordEncoder(10);

    private final String bootstrapPasscode;
    private final long sessionTtlHours;
    private final int maxFailedPasscodes;
    private final long lockoutMinutes;

    public OperatorAuthService(
            AssistantSettingsRepository settingsRepository,
            DeviceRepository deviceRepository,
            DeviceSessionRepository sessionRepository,
            DeviceService deviceService,
            AuthRateLimiter authRateLimiter,
            AppProperties appProperties,
            TransactionTemplate transactionTemplate,
            @Value("${app.security.operator-passcode:}") String bootstrapPasscode,
            @Value("${app.security.session-ttl-hours:12}") long sessionTtlHours,
            @Value("${app.security.max-failed-passcodes:5}") int maxFailedPasscodes,
            @Value("${app.security.lockout-minutes:15}") long lockoutMinutes
    ) {
        this.settingsRepository = settingsRepository;
        this.deviceRepository = deviceRepository;
        this.sessionRepository = sessionRepository;
        this.deviceService = deviceService;
        this.authRateLimiter = authRateLimiter;
        this.appProperties = appProperties;
        this.transactionTemplate = transactionTemplate;
        this.bootstrapPasscode = bootstrapPasscode == null ? "" : bootstrapPasscode.trim();
        this.sessionTtlHours = Math.max(1L, sessionTtlHours);
        this.maxFailedPasscodes = Math.max(3, maxFailedPasscodes);
        this.lockoutMinutes = Math.max(1L, lockoutMinutes);
    }

    @PostConstruct
    void seedBootstrapPasscodeIfEmpty() {
        if (bootstrapPasscode.length() < 6) {
            return;
        }
        transactionTemplate.executeWithoutResult(status ->
                settingsRepository.findById(AssistantSettings.DEFAULT_ROW_ID).ifPresent(settings -> {
                    if (settings.getPasscodeHash() == null || settings.getPasscodeHash().isBlank()) {
                        settings.setPasscodeHash(passwordEncoder.encode(bootstrapPasscode));
                        settingsRepository.save(settings);
                    }
                })
        );
    }

    public boolean isSecurityEnabled() {
        return appProperties.security() != null && appProperties.security().enabled();
    }

    public AuthStatusResponse getStatus(DeviceSession activeSession) {
        AssistantSettings settings = findDefaultSettings();
        boolean passcodeConfigured = hasPasscodeConfigured(settings);
        Instant now = Instant.now();
        boolean locked = settings.getPasscodeLockedUntil() != null && settings.getPasscodeLockedUntil().isAfter(now);
        long retryAfter = locked
                ? Math.max(1L, Duration.between(now, settings.getPasscodeLockedUntil()).getSeconds())
                : 0L;

        if (activeSession != null) {
            return new AuthStatusResponse(
                    isSecurityEnabled(),
                    passcodeConfigured,
                    true,
                    activeSession.getTokenId(),
                    activeSession.getDevice() != null ? activeSession.getDevice().getDeviceName() : null,
                    activeSession.getCsrfToken(),
                    activeSession.getExpiresAt(),
                    locked,
                    retryAfter
            );
        }

        return new AuthStatusResponse(
                isSecurityEnabled(),
                passcodeConfigured,
                false,
                null,
                null,
                null,
                null,
                locked,
                retryAfter
        );
    }

    public AuthStatusResponse setupPasscode(
            PasscodeSetupRequest request,
            DeviceSession activeSession,
            String clientIp
    ) {
        authRateLimiter.checkAllowed(clientIp);
        transactionTemplate.executeWithoutResult(status -> {
            AssistantSettings settings = findDefaultSettings();
            if (hasPasscodeConfigured(settings)) {
                if (activeSession == null) {
                    throw new ForbiddenException("Authentication required to change existing operator passcode.");
                }
                if (request.currentPasscode() == null
                        || !passwordEncoder.matches(request.currentPasscode(), settings.getPasscodeHash())) {
                    throw new UnauthorizedException("Current operator passcode is incorrect.");
                }
            }
            settings.setPasscodeHash(passwordEncoder.encode(request.newPasscode()));
            settings.setFailedPasscodeAttempts(0);
            settings.setPasscodeLockedUntil(null);
            settingsRepository.save(settings);
        });
        return getStatus(activeSession);
    }

    public LoginOutcome login(AuthLoginRequest request, String clientIp, boolean secureCookie) {
        authRateLimiter.checkAllowed(clientIp);

        AssistantSettings preCheck = findDefaultSettings();
        Instant now = Instant.now();
        if (preCheck.getPasscodeLockedUntil() != null && preCheck.getPasscodeLockedUntil().isAfter(now)) {
            long retryAfter = Math.max(1L, Duration.between(now, preCheck.getPasscodeLockedUntil()).getSeconds());
            throw new AuthRateLimitException("Too many failed passcode attempts. Try again later.", retryAfter);
        }
        if (!hasPasscodeConfigured(preCheck)) {
            throw new ForbiddenException("Operator passcode is not configured yet.");
        }
        if (!passwordEncoder.matches(request.passcode(), preCheck.getPasscodeHash())) {
            recordFailedPasscodeAttempt();
            throw new UnauthorizedException("Invalid operator passcode.");
        }

        String normalizedUid = (request.deviceUid() != null && !request.deviceUid().isBlank())
                ? request.deviceUid().trim().toLowerCase(Locale.ROOT)
                : UUID.randomUUID().toString();
        String deviceName = (request.deviceName() != null && !request.deviceName().isBlank())
                ? request.deviceName().trim()
                : "Operator Console";
        DeviceType deviceType = request.deviceType() != null ? request.deviceType() : DeviceType.WINDOWS_PWA;
        deviceService.registerOrUpdate(new DeviceRegistrationRequest(normalizedUid, deviceName, deviceType));

        String rawSecret = CryptoTokenUtil.generateOpaqueToken(32);
        String secretHash = CryptoTokenUtil.sha256Hex(rawSecret);
        String tokenId = UUID.randomUUID().toString();
        String csrfToken = CryptoTokenUtil.generateOpaqueToken(24);
        Instant expiresAt = now.plus(Duration.ofHours(sessionTtlHours));

        DeviceSession savedSession = transactionTemplate.execute(status -> {
            AssistantSettings settings = findDefaultSettings();
            settings.setFailedPasscodeAttempts(0);
            settings.setPasscodeLockedUntil(null);
            settingsRepository.save(settings);

            Device device = deviceRepository.findByDeviceUid(normalizedUid)
                    .orElseThrow(() -> new ResourceNotFoundException("Registered device not found."));
            DeviceSession created = new DeviceSession(device, tokenId, secretHash, csrfToken, expiresAt);
            created.markUsed();
            return sessionRepository.save(created);
        });

        ResponseCookie cookie = buildSessionCookie(tokenId + "." + rawSecret, Duration.ofHours(sessionTtlHours), secureCookie);
        return new LoginOutcome(getStatus(savedSession), cookie);
    }

    public Optional<DeviceSession> authenticateSessionToken(String rawCookieValue) {
        if (rawCookieValue == null || rawCookieValue.isBlank()) {
            return Optional.empty();
        }
        int dotIdx = rawCookieValue.indexOf('.');
        if (dotIdx <= 0 || dotIdx >= rawCookieValue.length() - 1) {
            return Optional.empty();
        }
        String tokenId = rawCookieValue.substring(0, dotIdx).trim();
        String rawSecret = rawCookieValue.substring(dotIdx + 1).trim();
        if (tokenId.isBlank() || rawSecret.isBlank()) {
            return Optional.empty();
        }
        String presentedHash = CryptoTokenUtil.sha256Hex(rawSecret);

        return transactionTemplate.execute(status -> {
            Optional<DeviceSession> opt = sessionRepository.findByTokenId(tokenId);
            if (opt.isEmpty()) {
                return Optional.empty();
            }
            DeviceSession session = opt.get();
            Instant now = Instant.now();
            if (session.isRevoked() || !session.getExpiresAt().isAfter(now)) {
                return Optional.empty();
            }
            if (session.getSessionSecretHash() == null
                    || !CryptoTokenUtil.constantTimeEquals(presentedHash, session.getSessionSecretHash())) {
                return Optional.empty();
            }
            // Touch device relationship cleanly inside active transaction before filter returns
            if (session.getDevice() != null) {
                session.getDevice().getDeviceName();
            }
            session.markUsed();
            return Optional.of(sessionRepository.save(session));
        });
    }

    public ResponseCookie logout(DeviceSession session, boolean secureCookie) {
        if (session != null) {
            transactionTemplate.executeWithoutResult(status ->
                    sessionRepository.findByTokenId(session.getTokenId()).ifPresent(existing -> {
                        existing.revoke();
                        sessionRepository.save(existing);
                    })
            );
        }
        return buildSessionCookie("", Duration.ZERO, secureCookie);
    }

    public List<SessionSummaryResponse> listSessions(DeviceSession currentSession) {
        String currentTokenId = currentSession != null ? currentSession.getTokenId() : null;
        Instant now = Instant.now();
        return transactionTemplate.execute(status ->
                sessionRepository.findAllByOrderByCreatedAtDesc().stream()
                        .filter(s -> !s.isRevoked() && s.getExpiresAt() != null && s.getExpiresAt().isAfter(now))
                        .map(s -> new SessionSummaryResponse(
                                s.getTokenId(),
                                s.getDevice() != null ? s.getDevice().getDeviceUid() : null,
                                s.getDevice() != null ? s.getDevice().getDeviceName() : null,
                                s.getDevice() != null ? s.getDevice().getDeviceType() : null,
                                currentTokenId != null && currentTokenId.equals(s.getTokenId()),
                                s.isRevoked(),
                                s.getExpiresAt(),
                                s.getLastUsedAt(),
                                s.getCreatedAt()
                        ))
                        .toList()
        );
    }

    public int revokeOtherSessions(DeviceSession currentSession) {
        String currentTokenId = currentSession != null ? currentSession.getTokenId() : null;
        Instant now = Instant.now();
        Integer count = transactionTemplate.execute(status -> {
            int revoked = 0;
            for (DeviceSession s : sessionRepository.findAllByOrderByCreatedAtDesc()) {
                if (!s.isRevoked()
                        && s.getExpiresAt() != null
                        && s.getExpiresAt().isAfter(now)
                        && (currentTokenId == null || !currentTokenId.equals(s.getTokenId()))) {
                    s.revoke();
                    sessionRepository.save(s);
                    revoked++;
                }
            }
            return revoked;
        });
        return count != null ? count : 0;
    }

    public SessionSummaryResponse revokeSession(String tokenId, DeviceSession currentSession) {
        if (tokenId == null || tokenId.isBlank()) {
            throw new ResourceNotFoundException("Session not found.");
        }
        String currentTokenId = currentSession != null ? currentSession.getTokenId() : null;
        return transactionTemplate.execute(status -> {
            DeviceSession target = sessionRepository.findByTokenId(tokenId.trim())
                    .orElseThrow(() -> new ResourceNotFoundException("Session not found: " + tokenId));
            target.revoke();
            DeviceSession saved = sessionRepository.save(target);
            return new SessionSummaryResponse(
                    saved.getTokenId(),
                    saved.getDevice() != null ? saved.getDevice().getDeviceUid() : null,
                    saved.getDevice() != null ? saved.getDevice().getDeviceName() : null,
                    saved.getDevice() != null ? saved.getDevice().getDeviceType() : null,
                    currentTokenId != null && currentTokenId.equals(saved.getTokenId()),
                    saved.isRevoked(),
                    saved.getExpiresAt(),
                    saved.getLastUsedAt(),
                    saved.getCreatedAt()
            );
        });
    }

    private void recordFailedPasscodeAttempt() {
        transactionTemplate.executeWithoutResult(status -> {
            AssistantSettings settings = findDefaultSettings();
            int nextAttempts = settings.getFailedPasscodeAttempts() + 1;
            settings.setFailedPasscodeAttempts(nextAttempts);
            if (nextAttempts >= maxFailedPasscodes) {
                settings.setPasscodeLockedUntil(Instant.now().plus(Duration.ofMinutes(lockoutMinutes)));
            }
            settingsRepository.save(settings);
        });
    }

    private boolean hasPasscodeConfigured(AssistantSettings settings) {
        return settings.getPasscodeHash() != null && !settings.getPasscodeHash().isBlank();
    }

    private AssistantSettings findDefaultSettings() {
        return settingsRepository.findById(AssistantSettings.DEFAULT_ROW_ID)
                .orElseThrow(() -> new ResourceNotFoundException("Assistant settings not initialized"));
    }

    private ResponseCookie buildSessionCookie(String value, Duration maxAge, boolean secure) {
        return ResponseCookie.from(SESSION_COOKIE_NAME, value)
                .httpOnly(true)
                .secure(secure)
                .path("/")
                .maxAge(maxAge)
                .sameSite(secure ? "None" : "Lax")
                .build();
    }

    public record LoginOutcome(AuthStatusResponse status, ResponseCookie sessionCookie) {
    }
}
