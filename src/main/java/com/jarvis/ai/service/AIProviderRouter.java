package com.jarvis.ai.service;

import com.jarvis.ai.exception.AIProviderUnavailableException;
import com.jarvis.ai.provider.AIProvider;
import com.jarvis.common.config.AppProperties;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;

/**
 * Resolves the active {@link AIProvider} configured for Jarvis.
 */
@Service
public class AIProviderRouter {

    private final Map<String, AIProvider> providers;
    private final String primaryProviderId;

    public AIProviderRouter(List<AIProvider> providerList, AppProperties appProperties) {
        this.providers = providerList.stream()
                .collect(Collectors.toUnmodifiableMap(AIProvider::providerId, Function.identity()));
        this.primaryProviderId = appProperties.ai() != null && appProperties.ai().primaryProvider() != null
                ? appProperties.ai().primaryProvider()
                : "gemini";
    }

    public AIProvider getPrimaryProvider() {
        AIProvider provider = providers.get(primaryProviderId);
        if (provider == null) {
            throw new AIProviderUnavailableException("Configured AI provider not registered: " + primaryProviderId);
        }
        return provider;
    }
}
