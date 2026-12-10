package com.jarvis.integration.news.dto;

import java.util.List;

/**
 * Verified RSS news headlines response with source attribution and retrieval timestamp.
 */
public record NewsResponse(
        String category,
        String feedSource,
        String retrievedAt,
        boolean untrustedExternalContent,
        List<NewsHeadline> articles
) {
    public record NewsHeadline(
            String title,
            String url,
            String source,
            String publishedAt,
            String summary
    ) {}
}
