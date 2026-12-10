package com.jarvis.integration.news.service;

import com.jarvis.integration.news.dto.NewsResponse;

/**
 * Provider-independent news headlines capability.
 */
public interface NewsService {
    NewsResponse getHeadlines(String category, int maxItems);
}
