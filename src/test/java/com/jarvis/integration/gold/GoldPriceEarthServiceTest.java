package com.jarvis.integration.gold;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withResourceNotFound;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.jarvis.common.exception.ResourceNotFoundException;
import com.jarvis.integration.gold.dto.GoldPriceResponse;
import com.jarvis.integration.gold.service.GoldPriceEarthService;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class GoldPriceEarthServiceTest {

    @Test
    void parsesGoldPriceEarthCountryPayloadWithPer10gCalculations() {
        RestClient.Builder builder = RestClient.builder().requestFactory(new SimpleClientHttpRequestFactory());
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();

        GoldPriceEarthService service = new GoldPriceEarthService(builder, "https://goldprice.earth");

        server.expect(requestTo("https://goldprice.earth/api/price/IND"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess("""
                        {
                          "country": "India",
                          "iso3": "IND",
                          "currency": "INR",
                          "fx_per_usd": 93.10,
                          "per_gram_24k": {
                            "spot": 11359.56,
                            "market": 13859.06,
                            "bank": 14666.38
                          },
                          "usd_per_oz": {
                            "spot": 3795.15
                          },
                          "per_gram_22k_market": 12704.14,
                          "updated": "2026-12-09T13:00:00Z"
                        }
                        """, MediaType.APPLICATION_JSON));

        GoldPriceResponse result = service.getGoldPrice("India");

        assertThat(result.country()).isEqualTo("India");
        assertThat(result.iso3()).isEqualTo("IND");
        assertThat(result.currency()).isEqualTo("INR");
        assertThat(result.perGram24kMarket()).isEqualTo(13859.06);
        assertThat(result.per10Grams24kMarket()).isEqualTo(138590.6);
        assertThat(result.perGram22kMarket()).isEqualTo(12704.14);
        assertThat(result.per10Grams22kMarket()).isEqualTo(127041.4);
        assertThat(result.source()).isEqualTo("GoldPrice.Earth");
        server.verify();
    }

    @Test
    void throwsNotFoundForUnknownCountryCode() {
        RestClient.Builder builder = RestClient.builder().requestFactory(new SimpleClientHttpRequestFactory());
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();

        GoldPriceEarthService service = new GoldPriceEarthService(builder, "https://goldprice.earth");

        server.expect(requestTo("https://goldprice.earth/api/price/ZZZ"))
                .andRespond(withResourceNotFound());

        assertThatThrownBy(() -> service.getGoldPrice("ZZZ"))
                .isInstanceOf(ResourceNotFoundException.class);
    }
}
