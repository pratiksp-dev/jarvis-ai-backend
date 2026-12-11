package com.jarvis.agent.tool.builtin;

import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/**
 * Shared website and YouTube URL resolution helper for both local desktop browser automation
 * and cloud/mobile browser-tab fallback execution.
 */
@Component
public class BrowserUrlResolver {

    private static final Pattern YOUTUBE_VIDEO_ID_PATTERN =
            Pattern.compile("\"videoRenderer\":\\{\"videoId\":\"([A-Za-z0-9_-]{11})\"");
    private static final Map<String, SiteRule> SITE_RULES = Map.ofEntries(
            Map.entry("youtube", new SiteRule("YouTube", "https://www.youtube.com/", "https://www.youtube.com/results?search_query=")),
            Map.entry("google", new SiteRule("Google", "https://www.google.com/", "https://www.google.com/search?q=")),
            Map.entry("amazon", new SiteRule("Amazon", "https://www.amazon.in/", "https://www.amazon.in/s?k=")),
            Map.entry("github", new SiteRule("GitHub", "https://github.com/", "https://github.com/search?q=")),
            Map.entry("wikipedia", new SiteRule("Wikipedia", "https://en.wikipedia.org/", "https://en.wikipedia.org/w/index.php?search=")),
            Map.entry("reddit", new SiteRule("Reddit", "https://www.reddit.com/", "https://www.reddit.com/search/?q=")),
            Map.entry("flipkart", new SiteRule("Flipkart", "https://www.flipkart.com/", "https://www.flipkart.com/search?q=")),
            Map.entry("linkedin", new SiteRule("LinkedIn", "https://www.linkedin.com/", "https://www.linkedin.com/search/results/all/?keywords=")),
            Map.entry("x", new SiteRule("X", "https://x.com/", "https://x.com/search?q=")),
            Map.entry("twitter", new SiteRule("X", "https://x.com/", "https://x.com/search?q=")),
            Map.entry("maps", new SiteRule("Google Maps", "https://www.google.com/maps", "https://www.google.com/maps/search/?api=1&query=")),
            Map.entry("gmail", new SiteRule("Gmail", "https://mail.google.com/", "https://mail.google.com/mail/u/0/#search/"))
    );

    private final RestClient restClient;

    @Autowired
    public BrowserUrlResolver(RestClient.Builder restClientBuilder) {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(3500);
        requestFactory.setReadTimeout(4500);
        this.restClient = restClientBuilder
                .requestFactory(requestFactory)
                .defaultHeader("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/126.0 Safari/537.36")
                .defaultHeader("Accept-Language", "en-US,en;q=0.9")
                .build();
    }

    public BrowserUrlResolver(RestClient restClient) {
        this.restClient = restClient;
    }

    public ResolvedSiteTarget resolveSiteTarget(String site, String query) {
        String rawSite = site == null ? "" : site.trim();
        String trimmedQuery = query == null ? "" : query.trim();
        String normalizedKey = rawSite.toLowerCase(Locale.ROOT)
                .replaceAll("^https?://", "")
                .replaceAll("^www\\.", "")
                .replaceAll("\\.(com|in|org|net)(/.*)?$", "")
                .trim();

        SiteRule rule = SITE_RULES.get(normalizedKey);
        if (rule != null) {
            String url = trimmedQuery.isBlank()
                    ? rule.homeUrl()
                    : rule.searchPrefix() + encode(trimmedQuery);
            return new ResolvedSiteTarget(rule.displayName(), sanitizeHttpUrl(url));
        }

        if (rawSite.equalsIgnoreCase("current")) {
            String url = trimmedQuery.isBlank()
                    ? "https://www.google.com/"
                    : "https://www.google.com/search?q=" + encode(trimmedQuery);
            return new ResolvedSiteTarget("Web", url);
        }

        String candidateUrl = rawSite.matches("(?i)^https?://.*")
                ? rawSite
                : (rawSite.contains(".") ? "https://" + rawSite : "https://www." + rawSite.toLowerCase(Locale.ROOT) + ".com");
        String safeHome = sanitizeHttpUrl(candidateUrl);
        if (trimmedQuery.isBlank()) {
            return new ResolvedSiteTarget(displaySiteName(safeHome, rawSite), safeHome);
        }
        URI parsed = URI.create(safeHome);
        String host = parsed.getHost() != null ? parsed.getHost() : "";
        String siteScopedSearch = "https://www.google.com/search?q=" + encode("site:" + host + " " + trimmedQuery);
        return new ResolvedSiteTarget(displaySiteName(safeHome, rawSite), siteScopedSearch);
    }

    public String buildGoogleSearchUrl(String query) {
        return "https://www.google.com/search?q=" + encode(query == null ? "" : query.trim());
    }

    public String buildYouTubeSearchUrl(String query) {
        return "https://www.youtube.com/results?search_query=" + encode(query == null ? "" : query.trim());
    }

    public YouTubeResolution resolveYouTubeWatchOrSearchUrl(String query) {
        String searchUrl = buildYouTubeSearchUrl(query);
        if (query == null || query.isBlank()) {
            return new YouTubeResolution("https://www.youtube.com/", false);
        }
        try {
            String html = restClient.get()
                    .uri(searchUrl)
                    .retrieve()
                    .body(String.class);
            if (html != null && !html.isBlank()) {
                Matcher matcher = YOUTUBE_VIDEO_ID_PATTERN.matcher(html);
                if (matcher.find()) {
                    String videoId = matcher.group(1);
                    return new YouTubeResolution("https://www.youtube.com/watch?v=" + videoId, true);
                }
            }
        } catch (Exception ignored) {
            // Fall back cleanly to direct YouTube search results URL
        }
        return new YouTubeResolution(searchUrl, false);
    }

    public String sanitizeHttpUrl(String rawUrl) {
        if (rawUrl == null || rawUrl.isBlank()) {
            throw new IllegalArgumentException("URL cannot be blank.");
        }
        String trimmed = rawUrl.trim();
        boolean hasExplicitScheme = trimmed.matches("(?i)^[a-z][a-z0-9+.-]*:.*");
        String candidate = hasExplicitScheme ? trimmed : "https://" + trimmed;
        URI uri = URI.create(candidate);
        String scheme = uri.getScheme() != null ? uri.getScheme().toLowerCase(Locale.ROOT) : "";
        if (!"http".equals(scheme) && !"https".equals(scheme)) {
            throw new IllegalArgumentException("Only http/https URLs are permitted.");
        }
        if (uri.getHost() == null || uri.getHost().isBlank()) {
            throw new IllegalArgumentException("Invalid URL host: " + rawUrl);
        }
        return uri.toString();
    }

    private String displaySiteName(String url, String fallback) {
        try {
            String host = URI.create(url).getHost();
            if (host != null && !host.isBlank()) {
                return host.replaceFirst("^www\\.", "");
            }
        } catch (Exception ignored) {
            // Fall back to raw label
        }
        return fallback;
    }

    private String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    private record SiteRule(String displayName, String homeUrl, String searchPrefix) {
    }

    public record ResolvedSiteTarget(String displayName, String url) {
    }

    public record YouTubeResolution(String url, boolean directVideoResolved) {
    }
}
