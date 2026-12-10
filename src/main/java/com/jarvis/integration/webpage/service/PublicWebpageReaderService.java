package com.jarvis.integration.webpage.service;

import com.jarvis.ai.exception.AIProviderException;
import com.jarvis.integration.webpage.dto.WebpageSummaryResponse;
import java.net.InetAddress;
import java.net.URI;
import java.time.Instant;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.util.HtmlUtils;

/**
 * Safely fetches and extracts plain text from public HTTP/HTTPS webpages,
 * rejecting localhost and private network targets (SSRF guard) and marking content as untrusted.
 */
@Service
public class PublicWebpageReaderService implements WebpageReaderService {

    @FunctionalInterface
    public interface HostAddressResolver {
        InetAddress[] resolve(String host) throws Exception;
    }

    private static final int MAX_HTML_CHARS = 250_000;
    private static final int MAX_EXCERPT_CHARS = 3_500;
    private static final Pattern TITLE_PATTERN = Pattern.compile("(?is)<title[^>]*>(.*?)</title>");
    private static final Pattern SCRIPT_STYLE_PATTERN = Pattern.compile("(?is)<(script|style|noscript|svg)[^>]*>.*?</\\1>");

    private final RestClient restClient;
    private final HostAddressResolver hostResolver;

    @Autowired
    public PublicWebpageReaderService(RestClient.Builder restClientBuilder) {
        this(restClientBuilder, InetAddress::getAllByName);
    }

    public PublicWebpageReaderService(RestClient.Builder restClientBuilder, HostAddressResolver hostResolver) {
        this.restClient = restClientBuilder
                .defaultHeader("User-Agent", "TejasPersonalAssistant/1.0")
                .build();
        this.hostResolver = hostResolver;
    }

    @Override
    public WebpageSummaryResponse readPublicPage(String rawUrl) {
        URI uri = validatePublicUri(rawUrl);

        String body;
        try {
            body = restClient.get()
                    .uri(uri)
                    .retrieve()
                    .body(String.class);
        } catch (RestClientException ex) {
            throw new AIProviderException("Failed to fetch webpage: " + ex.getMessage(), ex);
        }

        if (body == null || body.isBlank()) {
            throw new AIProviderException("Webpage returned empty content.");
        }

        String bounded = body.length() > MAX_HTML_CHARS ? body.substring(0, MAX_HTML_CHARS) : body;
        String title = extractTitle(bounded);
        String cleanText = extractPlainText(bounded);
        String excerpt = cleanText.length() > MAX_EXCERPT_CHARS
                ? cleanText.substring(0, MAX_EXCERPT_CHARS) + "..."
                : cleanText;

        return new WebpageSummaryResponse(
                uri.toString(),
                title,
                excerpt,
                excerpt.length(),
                Instant.now().toString(),
                true
        );
    }

    URI validatePublicUri(String rawUrl) {
        if (rawUrl == null || rawUrl.isBlank()) {
            throw new IllegalArgumentException("A valid public http(s) URL is required.");
        }
        URI uri;
        try {
            uri = URI.create(rawUrl.trim());
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("Malformed URL: " + rawUrl);
        }
        String scheme = uri.getScheme() != null ? uri.getScheme().toLowerCase(Locale.ROOT) : "";
        if (!"http".equals(scheme) && !"https".equals(scheme)) {
            throw new IllegalArgumentException("Only public http and https URLs are allowed.");
        }
        String host = uri.getHost();
        if (host == null || host.isBlank()) {
            throw new IllegalArgumentException("URL host is missing.");
        }
        String lowerHost = host.toLowerCase(Locale.ROOT);
        if ("localhost".equals(lowerHost) || lowerHost.endsWith(".local") || lowerHost.endsWith(".internal")) {
            throw new IllegalArgumentException("Local and internal network addresses cannot be accessed.");
        }
        try {
            for (InetAddress addr : hostResolver.resolve(host)) {
                if (addr.isAnyLocalAddress()
                        || addr.isLoopbackAddress()
                        || addr.isLinkLocalAddress()
                        || addr.isSiteLocalAddress()
                        || addr.isMulticastAddress()) {
                    throw new IllegalArgumentException("Private or loopback network addresses are blocked.");
                }
            }
        } catch (IllegalArgumentException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new AIProviderException("Could not resolve host: " + host, ex);
        }
        return uri;
    }

    private String extractTitle(String html) {
        Matcher m = TITLE_PATTERN.matcher(html);
        if (!m.find()) {
            return "";
        }
        return HtmlUtils.htmlUnescape(m.group(1)).replaceAll("\\s+", " ").trim();
    }

    private String extractPlainText(String html) {
        String withoutScripts = SCRIPT_STYLE_PATTERN.matcher(html).replaceAll(" ");
        String noTags = withoutScripts.replaceAll("<[^>]+>", " ");
        return HtmlUtils.htmlUnescape(noTags).replaceAll("\\s+", " ").trim();
    }
}
