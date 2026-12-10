package com.jarvis.integration.search.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.jarvis.ai.exception.AIProviderException;
import com.jarvis.integration.common.RssFeedParser;
import com.jarvis.integration.common.RssFeedParser.RssEntry;
import com.jarvis.integration.search.dto.WebSearchResponse;
import com.jarvis.integration.search.dto.WebSearchResponse.SearchResultItem;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

/**
 * Keyless modular web search combining DuckDuckGo Instant Answer, Wikimedia Search,
 * and live RSS search feeds with honest fallback when upstream providers fail.
 */
@Service
public class MultiSourceWebSearchService implements WebSearchService {

    private static final String USER_AGENT = "TejasPersonalAssistant/1.0";

    private final RestClient duckDuckGoClient;
    private final RestClient wikimediaClient;
    private final RestClient newsSearchClient;

    public MultiSourceWebSearchService(
            RestClient.Builder restClientBuilder,
            @Value("${app.integrations.search.duckduckgo-base-url:https://api.duckduckgo.com}") String ddgBaseUrl,
            @Value("${app.integrations.search.wikimedia-base-url:https://en.wikipedia.org}") String wikiBaseUrl,
            @Value("${app.integrations.search.rss-search-base-url:https://news.google.com}") String rssSearchBaseUrl
    ) {
        this.duckDuckGoClient = restClientBuilder.baseUrl(ddgBaseUrl).defaultHeader("User-Agent", USER_AGENT).build();
        this.wikimediaClient = restClientBuilder.baseUrl(wikiBaseUrl).defaultHeader("User-Agent", USER_AGENT).build();
        this.newsSearchClient = restClientBuilder.baseUrl(rssSearchBaseUrl).defaultHeader("User-Agent", USER_AGENT).build();
    }

    @Override
    public WebSearchResponse search(String query, int maxResults) {
        if (query == null || query.isBlank()) {
            throw new IllegalArgumentException("Search query is required");
        }
        String trimmed = query.trim();
        int cap = Math.min(10, Math.max(1, maxResults));

        Map<String, SearchResultItem> deduped = new LinkedHashMap<>();
        List<String> providersUsed = new ArrayList<>();
        int failures = 0;

        try {
            if (queryDuckDuckGo(trimmed, deduped, cap)) {
                providersUsed.add("DuckDuckGo");
            }
        } catch (Exception ex) {
            failures++;
        }

        try {
            if (queryRssSearch(trimmed, deduped, cap)) {
                providersUsed.add("RSS Web News");
            }
        } catch (Exception ex) {
            failures++;
        }

        try {
            if (deduped.size() < cap && queryWikimedia(trimmed, deduped, cap)) {
                providersUsed.add("Wikimedia");
            }
        } catch (Exception ex) {
            failures++;
        }

        if (deduped.isEmpty() && failures >= 3) {
            throw new AIProviderException("All live search providers failed to respond. Please try again shortly.");
        }

        List<SearchResultItem> items = deduped.values().stream().limit(cap).toList();
        return new WebSearchResponse(
                trimmed,
                items,
                providersUsed,
                Instant.now().toString(),
                true
        );
    }

    private boolean queryDuckDuckGo(String query, Map<String, SearchResultItem> out, int cap) {
        JsonNode root = duckDuckGoClient.get()
                .uri("/?q={q}&format=json&no_html=1&skip_disambig=1", query)
                .retrieve()
                .body(JsonNode.class);
        if (root == null) return false;

        boolean added = false;
        String abs = root.path("AbstractText").asText("").trim();
        String absUrl = root.path("AbstractURL").asText("").trim();
        String heading = root.path("Heading").asText(query).trim();
        if (!abs.isBlank() && !absUrl.isBlank()) {
            out.putIfAbsent(absUrl, new SearchResultItem(heading, absUrl, abs, "DuckDuckGo", ""));
            added = true;
        }

        JsonNode related = root.path("RelatedTopics");
        if (related.isArray()) {
            for (JsonNode topic : related) {
                if (out.size() >= cap) break;
                String text = topic.path("Text").asText("").trim();
                String url = topic.path("FirstURL").asText("").trim();
                if (!text.isBlank() && !url.isBlank()) {
                    out.putIfAbsent(url, new SearchResultItem(heading, url, text, "DuckDuckGo", ""));
                    added = true;
                }
            }
        }
        return added;
    }

    private boolean queryWikimedia(String query, Map<String, SearchResultItem> out, int cap) {
        JsonNode root = wikimediaClient.get()
                .uri("/w/api.php?action=query&list=search&srsearch={q}&srlimit={limit}&format=json", query, cap)
                .retrieve()
                .body(JsonNode.class);
        if (root == null) return false;

        JsonNode results = root.path("query").path("search");
        if (!results.isArray() || results.isEmpty()) return false;

        boolean added = false;
        for (JsonNode item : results) {
            if (out.size() >= cap) break;
            String title = item.path("title").asText("").trim();
            if (title.isBlank()) continue;
            String snippet = item.path("snippet").asText("").replaceAll("<[^>]+>", "").trim();
            String url = "https://en.wikipedia.org/wiki/" + URLEncoder.encode(title.replace(' ', '_'), StandardCharsets.UTF_8);
            String ts = item.path("timestamp").asText("");
            out.putIfAbsent(url, new SearchResultItem(title, url, snippet, "Wikimedia", ts));
            added = true;
        }
        return added;
    }

    private boolean queryRssSearch(String query, Map<String, SearchResultItem> out, int cap) {
        String xml = newsSearchClient.get()
                .uri("/rss/search?q={q}&hl=en-IN&gl=IN&ceid=IN:en", query)
                .retrieve()
                .body(String.class);
        List<RssEntry> entries = RssFeedParser.parseItems(xml, cap);
        boolean added = false;
        for (RssEntry e : entries) {
            if (out.size() >= cap) break;
            String snippet = e.source().isBlank() ? e.summary() : e.source() + (e.summary().isBlank() ? "" : " — " + e.summary());
            out.putIfAbsent(e.link(), new SearchResultItem(e.title(), e.link(), snippet, "RSS Web Search", e.publishedAt()));
            added = true;
        }
        return added;
    }
}
