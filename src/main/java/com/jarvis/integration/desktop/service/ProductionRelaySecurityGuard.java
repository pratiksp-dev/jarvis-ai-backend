package com.jarvis.integration.desktop.service;

import com.jarvis.common.config.AppProperties;
import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.stereotype.Component;

/**
 * Enforces deployment-readiness invariants so remote desktop relay execution can never be exposed
 * in production without operator authentication enabled.
 */
@Component
public class ProductionRelaySecurityGuard {

    private final Environment environment;
    private final AppProperties appProperties;
    private final boolean relayEnabled;

    public ProductionRelaySecurityGuard(
            Environment environment,
            AppProperties appProperties,
            @Value("${app.windows-agent.relay-enabled:false}") boolean relayEnabled
    ) {
        this.environment = environment;
        this.appProperties = appProperties;
        this.relayEnabled = relayEnabled;
    }

    @PostConstruct
    void validateStartupInvariants() {
        validate(environment.acceptsProfiles(Profiles.of("prod")),
                appProperties.security() != null && appProperties.security().enabled(),
                relayEnabled);
    }

    public void validate(boolean prodProfile, boolean securityEnabled, boolean remoteRelayEnabled) {
        if (prodProfile && remoteRelayEnabled && !securityEnabled) {
            throw new IllegalStateException(
                    "Unsafe production configuration: app.windows-agent.relay-enabled=true requires app.security.enabled=true.");
        }
    }
}
