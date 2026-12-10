package com.jarvis.integration.news.service;

import com.jarvis.ai.exception.AIProviderException;
import com.jarvis.integration.common.RssFeedParser;
import com.jarvis.integration.common.RssFeedParser.RssEntry;
import com.jarvis.integration.news.dto.NewsResponse;
import com.jarvis.integration.news.dto.NewsResponse.NewsHeadline;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

/**
 * Keyless RSS news reader fetching headlines by category with source attribution and XXE-safe parsing.
 */
@Service
public class RssNewsService implements NewsService {

    private final RestClient restClient;
    private final Map<String, String> categoryUrls;

    public RssNewsService(
            RestClient.Builder restClientBuilder,
            @Value("${app.integrations.news.top-url:https://news.google.com/rss?hl=en-IN&gl=IN&ceid=IN:en}") String topUrl,
            @Value("${app.integrations.news.india-url:https://news.google.com/rss/headlines/section/topic/NATION?hl=en-IN&gl=IN&ceid=IN:en}") String indiaUrl,
            @Value("${app.integrations.news.technology-url:https://feeds.bbci.co.uk/news/technology/rss.xml}") String techUrl,
            @Value("${app.integrations.news.business-url:https://feeds.bbci.co.uk/news/business/rss.xml}") String businessUrl,
            @Value("${app.integrations.news.science-url:https://feeds.bbci.co.uk/news/science_and_environment/rss.xml}") String scienceUrl,
            @Value("${app.integrations.news.world-url:https://feeds.bbci.co.uk/news/world/rss.xml}") String worldUrl
    ) {
        this.restClient = restClientBuilder
                .defaultHeader("User-Agent", "TejasPersonalAssistant/1.0")
                .build();
        this.categoryUrls = Map.of(
                "TOP", topUrl,
                "INDIA", indiaUrl,
                "TECHNOLOGY", techUrl,
                "BUSINESS", businessUrl,
                "SCIENCE", scienceUrl,
                "WORLD", worldUrl
        );
    }

    @Override
    public NewsResponse getHeadlines(String category, int maxItems) {
        String normalized = (category == null || category.isBlank())
                ? "TOP"
                : category.trim().toUpperCase(Locale.ROOT);
        String feedUrl = categoryUrls.getOrDefault(normalized, categoryUrls.get("TOP"));
        String resolvedCategory = categoryUrls.containsKey(normalized) ? normalized : "TOP";
        int cap = Math.min(10, Math.max(1, maxItems));

        try {
            String xml = restClient.get()
                    .uri(feedUrl)
                    .retrieve()
                    .body(String.class);

            List<RssEntry> entries = RssFeedParser.parseItems(xml, cap);
            List<NewsHeadline> headlines = entries.stream()
                    .map(e -> new NewsHeadline(e.title(), e.link(), e.source(), e.publishedAt(), e.summary()))
                    .toList();

            if (headlines.isEmpty()) {
                throw new AIProviderException("No headlines returned by RSS feed.");
            }

            return new NewsResponse(
                    resolvedCategory,
                    feedUrl,
                    Instant.now().toString(),
                    true,
                    headlines
            );
        } catch (AIProviderException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new AIProviderException("Failed to fetch live RSS news: " + ex.getMessage(), ex);
        }
    }
}
