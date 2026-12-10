package com.jarvis.integration.search.dto;

import java.util.List;

/**
 * Aggregated web search response with verified source attributions and provider fallbacks.
 */
public record WebSearchResponse(
        String query,
        List<SearchResultItem> results,
        List<String> providersUsed,
        String retrievedAt,
        boolean untrustedExternalContent
) {
    public record SearchResultItem(
            String title,
            String url,
            String snippet,
            String sourceProvider,
            String publishedAt
    ) {}
}
