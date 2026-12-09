package com.jarvis.ai.provider;

import com.jarvis.ai.model.AIRequest;
import com.jarvis.ai.model.AIResponse;

/**
 * Provider-independent contract for conversational AI reasoning engines.
 */
public interface AIProvider {

    String providerId();

    boolean isConfigured();

    AIResponse generateReply(AIRequest request);
}
