package com.jarvis.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.jarvis.ai.exception.AIProviderException;
import com.jarvis.integration.currency.dto.CurrencyConversionResponse;
import com.jarvis.integration.currency.service.FrankfurterCurrencyService;
import com.jarvis.integration.news.dto.NewsResponse;
import com.jarvis.integration.news.service.RssNewsService;
import com.jarvis.integration.search.dto.WebSearchResponse;
import com.jarvis.integration.search.service.MultiSourceWebSearchService;
import com.jarvis.integration.webpage.dto.WebpageSummaryResponse;
import com.jarvis.integration.webpage.service.PublicWebpageReaderService;
import java.net.InetAddress;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class WebAndCurrencyIntegrationsTest {

    @Test
    void webSearchAggregatesFreeProvidersAndFallsBackCleanlyWhenOneFails() {
        RestClient.Builder builder = RestClient.builder().requestFactory(new SimpleClientHttpRequestFactory());
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();

        MultiSourceWebSearchService service = new MultiSourceWebSearchService(
                builder,
                "https://api.duckduckgo.com",
                "https://en.wikipedia.org",
                "https://news.google.com"
        );

        server.expect(requestTo("https://api.duckduckgo.com/?q=ISRO&format=json&no_html=1&skip_disambig=1"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withServerError());

        server.expect(requestTo("https://news.google.com/rss/search?q=ISRO&hl=en-IN&gl=IN&ceid=IN:en"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess("""
                        <?xml version="1.0" encoding="UTF-8"?>
                        <rss version="2.0"><channel><title>Google News</title>
                        <item>
                          <title>ISRO schedules next mission</title>
                          <link>https://example.org/isro-news</link>
                          <pubDate>Wed, 09 Dec 2026 12:00:00 GMT</pubDate>
                          <source>ISRO Press</source>
                        </item>
                        </channel></rss>
                        """, MediaType.APPLICATION_XML));

        server.expect(requestTo("https://en.wikipedia.org/w/api.php?action=query&list=search&srsearch=ISRO&srlimit=5&format=json"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess("""
                        {
                          "query": {
                            "search": [
                              { "title": "ISRO", "snippet": "Indian Space Research Organisation", "timestamp": "2026-12-01T00:00:00Z" }
                            ]
                          }
                        }
                        """, MediaType.APPLICATION_JSON));

        WebSearchResponse response = service.search("ISRO", 5);

        assertThat(response.untrustedExternalContent()).isTrue();
        assertThat(response.providersUsed()).containsExactly("RSS Web News", "Wikimedia");
        assertThat(response.results()).hasSize(2);
        assertThat(response.results().get(0).url()).isEqualTo("https://example.org/isro-news");
        assertThat(response.results().get(1).url()).isEqualTo("https://en.wikipedia.org/wiki/ISRO");
        server.verify();
    }

    @Test
    void webSearchThrowsHonestlyWhenAllProvidersFail() {
        RestClient.Builder builder = RestClient.builder().requestFactory(new SimpleClientHttpRequestFactory());
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();

        MultiSourceWebSearchService service = new MultiSourceWebSearchService(
                builder,
                "https://api.duckduckgo.com",
                "https://en.wikipedia.org",
                "https://news.google.com"
        );

        server.expect(requestTo("https://api.duckduckgo.com/?q=anything&format=json&no_html=1&skip_disambig=1"))
                .andRespond(withServerError());
        server.expect(requestTo("https://news.google.com/rss/search?q=anything&hl=en-IN&gl=IN&ceid=IN:en"))
                .andRespond(withServerError());
        server.expect(requestTo("https://en.wikipedia.org/w/api.php?action=query&list=search&srsearch=anything&srlimit=3&format=json"))
                .andRespond(withServerError());

        assertThatThrownBy(() -> service.search("anything", 3))
                .isInstanceOf(AIProviderException.class)
                .hasMessageContaining("All live search providers failed");
    }

    @Test
    void webpageReaderExtractsTextStripsScriptsAndBlocksLocalSsrfTargets() {
        RestClient.Builder builder = RestClient.builder().requestFactory(new SimpleClientHttpRequestFactory());
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();

        PublicWebpageReaderService reader = new PublicWebpageReaderService(
                builder,
                host -> switch (host) {
                    case "192.168.1.10" -> new InetAddress[]{InetAddress.getByAddress(host, new byte[]{(byte) 192, (byte) 168, 1, 10})};
                    case "127.0.0.1" -> new InetAddress[]{InetAddress.getByAddress(host, new byte[]{127, 0, 0, 1})};
                    default -> new InetAddress[]{InetAddress.getByAddress(host, new byte[]{93, (byte) 184, (byte) 216, 34})};
                }
        );

        assertThatThrownBy(() -> reader.readPublicPage("http://localhost:8080/api/v1/settings"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> reader.readPublicPage("http://127.0.0.1/admin"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> reader.readPublicPage("http://192.168.1.10/"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> reader.readPublicPage("file:///C:/Windows/win.ini"))
                .isInstanceOf(IllegalArgumentException.class);

        server.expect(requestTo("https://example.org/article"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess("""
                        <html>
                          <head><title>Public Science Update</title></head>
                          <body>
                            <script>alert('ignore me');</script>
                            <h1>New Solar Milestone</h1>
                            <p>Clean energy output rose 18% this year.</p>
                          </body>
                        </html>
                        """, MediaType.TEXT_HTML));

        WebpageSummaryResponse summary = reader.readPublicPage("https://example.org/article");

        assertThat(summary.title()).isEqualTo("Public Science Update");
        assertThat(summary.excerpt()).contains("New Solar Milestone").contains("Clean energy output rose 18%");
        assertThat(summary.excerpt()).doesNotContain("alert");
        assertThat(summary.untrustedExternalContent()).isTrue();
        server.verify();
    }

    @Test
    void newsReaderParsesRssHeadlinesSafely() {
        RestClient.Builder builder = RestClient.builder().requestFactory(new SimpleClientHttpRequestFactory());
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();

        RssNewsService service = new RssNewsService(
                builder,
                "https://news.google.com/rss",
                "https://news.google.com/india",
                "https://feeds.bbci.co.uk/news/technology/rss.xml",
                "https://feeds.bbci.co.uk/news/business/rss.xml",
                "https://feeds.bbci.co.uk/news/science/rss.xml",
                "https://feeds.bbci.co.uk/news/world/rss.xml"
        );

        server.expect(requestTo("https://feeds.bbci.co.uk/news/technology/rss.xml"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess("""
                        <?xml version="1.0" encoding="UTF-8"?>
                        <rss version="2.0"><channel><title>BBC News - Technology</title>
                        <item>
                          <title>AI Hardware Advances</title>
                          <link>https://www.bbc.co.uk/news/tech-1</link>
                          <pubDate>Wed, 09 Dec 2026 18:00:00 GMT</pubDate>
                          <description>&lt;p&gt;New low-power chips announced.&lt;/p&gt;</description>
                        </item>
                        </channel></rss>
                        """, MediaType.APPLICATION_XML));

        NewsResponse news = service.getHeadlines("technology", 3);

        assertThat(news.category()).isEqualTo("TECHNOLOGY");
        assertThat(news.untrustedExternalContent()).isTrue();
        assertThat(news.articles()).hasSize(1);
        assertThat(news.articles().get(0).title()).isEqualTo("AI Hardware Advances");
        assertThat(news.articles().get(0).url()).isEqualTo("https://www.bbc.co.uk/news/tech-1");
        server.verify();
    }

    @Test
    void currencyServiceConvertsViaFrankfurterAndIncludesRateDateAndSource() {
        RestClient.Builder builder = RestClient.builder().requestFactory(new SimpleClientHttpRequestFactory());
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();

        FrankfurterCurrencyService service = new FrankfurterCurrencyService(builder, "https://api.frankfurter.dev");

        server.expect(requestTo("https://api.frankfurter.dev/v1/latest?base=USD&symbols=INR"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess("""
                        {"amount":1.0,"base":"USD","date":"2026-12-09","rates":{"INR":92.5}}
                        """, MediaType.APPLICATION_JSON));

        CurrencyConversionResponse res = service.convert(100, "usd", "inr");

        assertThat(res.fromCurrency()).isEqualTo("USD");
        assertThat(res.toCurrency()).isEqualTo("INR");
        assertThat(res.exchangeRate()).isEqualTo(92.5);
        assertThat(res.convertedAmount()).isEqualTo(9250.0);
        assertThat(res.rateDate()).isEqualTo("2026-12-09");
        assertThat(res.source()).contains("Frankfurter");
        server.verify();
    }
}
