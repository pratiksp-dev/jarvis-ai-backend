package com.jarvis.integration.gold;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jarvis.integration.gold.dto.GoldPriceResponse;
import com.jarvis.integration.gold.service.GoldPriceService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class GoldPriceControllerIntegrationTest {

    @TestConfiguration
    static class StubGoldConfig {
        @Bean
        @Primary
        GoldPriceService stubGoldPriceService() {
            return country -> new GoldPriceResponse(
                    "India",
                    "IND",
                    "INR",
                    11359.56,
                    13859.06,
                    138590.6,
                    12704.14,
                    127041.4,
                    3795.15,
                    93.10,
                    "2026-12-09T13:00:00Z",
                    "GoldPrice.Earth"
            );
        }
    }

    @Autowired
    private MockMvc mockMvc;

    @Test
    void returnsGoldPriceTelemetryForIndiaByDefault() throws Exception {
        mockMvc.perform(get("/api/v1/integrations/gold"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.iso3").value("IND"))
                .andExpect(jsonPath("$.currency").value("INR"))
                .andExpect(jsonPath("$.perGram24kMarket").value(13859.06))
                .andExpect(jsonPath("$.per10Grams22kMarket").value(127041.4))
                .andExpect(jsonPath("$.source").value("GoldPrice.Earth"));
    }
}
