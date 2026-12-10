package com.jarvis.integration.webpage.service;

import com.jarvis.integration.webpage.dto.WebpageSummaryResponse;

/**
 * Read-only webpage fetcher and text extractor for public HTTP(S) URLs.
 */
public interface WebpageReaderService {
    WebpageSummaryResponse readPublicPage(String url);
}
