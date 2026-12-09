package com.jarvis.integration.weather;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jarvis.integration.weather.dto.WeatherResponse;
import com.jarvis.integration.weather.service.WeatherService;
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
class WeatherControllerIntegrationTest {

    @TestConfiguration
    static class StubWeatherConfig {
        @Bean
        @Primary
        WeatherService stubWeatherService() {
            return new WeatherService() {
                @Override
                public WeatherResponse getCurrentWeather(String location) {
                    return new WeatherResponse(
                            location,
                            "United States",
                            40.71,
                            -74.00,
                            5.0,
                            2.5,
                            60,
                            12.0,
                            "Clear sky",
                            "2026-12-09T08:15",
                            "open-meteo"
                    );
                }

                @Override
                public WeatherResponse getCurrentWeatherByCoordinates(double latitude, double longitude) {
                    return new WeatherResponse(
                            "Pune",
                            "India",
                            latitude,
                            longitude,
                            28.4,
                            28.0,
                            34,
                            3.0,
                            "Clear sky",
                            "2026-12-09T18:45",
                            "open-meteo"
                    );
                }
            };
        }
    }

    @Autowired
    private MockMvc mockMvc;

    @Test
    void returnsCurrentWeatherForExplicitCityAndDeviceCoordinates() throws Exception {
        mockMvc.perform(get("/api/v1/integrations/weather").param("location", "New York"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.location").value("New York"))
                .andExpect(jsonPath("$.temperatureC").value(5.0));

        mockMvc.perform(get("/api/v1/integrations/weather")
                        .param("lat", "18.52")
                        .param("lon", "73.85"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.location").value("Pune"))
                .andExpect(jsonPath("$.temperatureC").value(28.4));
    }

    @Test
    void returns400WhenNeitherLocationNorCoordinatesProvided() throws Exception {
        mockMvc.perform(get("/api/v1/integrations/weather"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
    }
}
