package com.jarvis.integration.weather;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.jarvis.common.exception.ResourceNotFoundException;
import com.jarvis.integration.location.service.NominatimLocationService;
import com.jarvis.integration.weather.dto.WeatherResponse;
import com.jarvis.integration.weather.service.OpenMeteoWeatherService;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class OpenMeteoWeatherServiceTest {

    @Test
    void resolvesExplicitCityAndParsesCurrentWeather() {
        RestClient.Builder builder = RestClient.builder().requestFactory(new SimpleClientHttpRequestFactory());
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();

        OpenMeteoWeatherService service = new OpenMeteoWeatherService(
                builder,
                new NominatimLocationService(builder, "https://nominatim.openstreetmap.org"),
                "https://geocoding-api.open-meteo.com",
                "https://api.open-meteo.com"
        );

        server.expect(requestTo("https://geocoding-api.open-meteo.com/v1/search?name=New%20York&count=1&language=en&format=json"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess("""
                        {
                          "results": [
                            { "name": "New York", "country": "United States", "latitude": 40.7128, "longitude": -74.006 }
                          ]
                        }
                        """, MediaType.APPLICATION_JSON));

        server.expect(requestTo("https://api.open-meteo.com/v1/forecast?latitude=40.7128&longitude=-74.006&current=temperature_2m,apparent_temperature,relative_humidity_2m,wind_speed_10m,weather_code&timezone=auto"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess("""
                        {
                          "current": {
                            "time": "2026-12-09T08:15",
                            "temperature_2m": 4.2,
                            "apparent_temperature": 1.5,
                            "relative_humidity_2m": 62,
                            "wind_speed_10m": 14.0,
                            "weather_code": 1
                          }
                        }
                        """, MediaType.APPLICATION_JSON));

        WeatherResponse result = service.getCurrentWeather("New York");

        assertThat(result.location()).isEqualTo("New York");
        assertThat(result.country()).isEqualTo("United States");
        assertThat(result.temperatureC()).isEqualTo(4.2);
        assertThat(result.condition()).isEqualTo("Mainly clear");
        server.verify();
    }

    @Test
    void resolvesDeviceCoordinatesWithReverseGeocodingAndFallback() {
        RestClient.Builder builder = RestClient.builder().requestFactory(new SimpleClientHttpRequestFactory());
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();

        OpenMeteoWeatherService service = new OpenMeteoWeatherService(
                builder,
                new NominatimLocationService(builder, "https://nominatim.openstreetmap.org"),
                "https://geocoding-api.open-meteo.com",
                "https://api.open-meteo.com"
        );

        server.expect(requestTo("https://nominatim.openstreetmap.org/reverse?lat=18.5204&lon=73.8567&format=json"))
                .andRespond(withServerError());

        server.expect(requestTo("https://api.open-meteo.com/v1/forecast?latitude=18.5204&longitude=73.8567&current=temperature_2m,apparent_temperature,relative_humidity_2m,wind_speed_10m,weather_code&timezone=auto"))
                .andRespond(withSuccess("""
                        {
                          "current": {
                            "time": "2026-12-09T18:45",
                            "temperature_2m": 28.4,
                            "apparent_temperature": 28.0,
                            "relative_humidity_2m": 34,
                            "wind_speed_10m": 3.0,
                            "weather_code": 0
                          }
                        }
                        """, MediaType.APPLICATION_JSON));

        WeatherResponse result = service.getCurrentWeatherByCoordinates(18.5204, 73.8567);

        assertThat(result.location()).isEqualTo("Your Current Location");
        assertThat(result.temperatureC()).isEqualTo(28.4);
        assertThat(result.condition()).isEqualTo("Clear sky");
        server.verify();
    }

    @Test
    void throwsNotFoundWhenGeocodingReturnsNoResults() {
        RestClient.Builder builder = RestClient.builder().requestFactory(new SimpleClientHttpRequestFactory());
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();

        OpenMeteoWeatherService service = new OpenMeteoWeatherService(
                builder,
                new NominatimLocationService(builder, "https://nominatim.openstreetmap.org"),
                "https://geocoding-api.open-meteo.com",
                "https://api.open-meteo.com"
        );

        server.expect(requestTo("https://geocoding-api.open-meteo.com/v1/search?name=AtlantisXYZ&count=1&language=en&format=json"))
                .andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> service.getCurrentWeather("AtlantisXYZ"))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining("AtlantisXYZ");
    }
}
