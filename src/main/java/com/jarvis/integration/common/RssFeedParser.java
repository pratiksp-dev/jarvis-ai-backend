package com.jarvis.integration.common;

import java.io.StringReader;
import java.util.ArrayList;
import java.util.List;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import org.springframework.web.util.HtmlUtils;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;

/**
 * XXE-safe RSS 2.0 XML parser shared by live news and RSS-backed search adapters.
 */
public final class RssFeedParser {

    private RssFeedParser() {}

    public record RssEntry(
            String title,
            String link,
            String source,
            String publishedAt,
            String summary
    ) {}

    public static List<RssEntry> parseItems(String xml, int maxItems) {
        if (xml == null || xml.isBlank()) {
            return List.of();
        }
        try {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
            factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
            factory.setXIncludeAware(false);
            factory.setExpandEntityReferences(false);

            Document doc = factory.newDocumentBuilder().parse(new InputSource(new StringReader(xml)));
            String channelTitle = textOfFirst(doc.getDocumentElement(), "title");
            NodeList itemNodes = doc.getElementsByTagName("item");

            int cap = Math.min(itemNodes.getLength(), Math.max(1, maxItems));
            List<RssEntry> entries = new ArrayList<>(cap);
            for (int i = 0; i < cap; i++) {
                Node node = itemNodes.item(i);
                if (!(node instanceof Element item)) continue;

                String title = cleanText(textOfFirst(item, "title"));
                String link = cleanText(textOfFirst(item, "link"));
                String pubDate = cleanText(textOfFirst(item, "pubDate"));
                String source = cleanText(textOfFirst(item, "source"));
                if (source.isBlank()) {
                    source = cleanText(channelTitle);
                }
                String desc = cleanHtmlSnippet(textOfFirst(item, "description"));
                if (!title.isBlank() && !link.isBlank()) {
                    entries.add(new RssEntry(title, link, source, pubDate, desc));
                }
            }
            return entries;
        } catch (Exception ex) {
            throw new IllegalStateException("Unable to parse RSS feed XML: " + ex.getMessage(), ex);
        }
    }

    private static String textOfFirst(Element parent, String tag) {
        if (parent == null) return "";
        NodeList list = parent.getElementsByTagName(tag);
        if (list.getLength() == 0) return "";
        String content = list.item(0).getTextContent();
        return content != null ? content.trim() : "";
    }

    private static String cleanText(String raw) {
        if (raw == null || raw.isBlank()) return "";
        return HtmlUtils.htmlUnescape(raw).replaceAll("\\s+", " ").trim();
    }

    private static String cleanHtmlSnippet(String raw) {
        if (raw == null || raw.isBlank()) return "";
        String unescaped = HtmlUtils.htmlUnescape(raw);
        String noTags = unescaped.replaceAll("<[^>]+>", " ").replaceAll("\\s+", " ").trim();
        return noTags.length() <= 260 ? noTags : noTags.substring(0, 257) + "...";
    }
}
