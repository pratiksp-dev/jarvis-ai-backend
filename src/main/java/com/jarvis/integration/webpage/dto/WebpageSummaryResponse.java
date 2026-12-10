package com.jarvis.integration.webpage.dto;

/**
 * Extracted plain-text summary of a public webpage flagged explicitly as untrusted external content.
 */
public record WebpageSummaryResponse(
        String url,
        String title,
        String excerpt,
        int characterCount,
        String retrievedAt,
        boolean untrustedExternalContent
) {}
