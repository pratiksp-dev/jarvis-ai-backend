package com.jarvis.integration.search.service;

import com.jarvis.integration.search.dto.WebSearchResponse;

/**
 * Provider-independent web search capability.
 */
public interface WebSearchService {
    WebSearchResponse search(String query, int maxResults);
}
