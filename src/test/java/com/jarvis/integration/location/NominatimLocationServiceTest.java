package com.jarvis.integration.location;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.jarvis.integration.location.dto.ResolvedLocation;
import com.jarvis.integration.location.service.NominatimLocationService;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class NominatimLocationServiceTest {

    @Test
    void parsesAddressFieldsAndCachesRepeatedLookups() {
        RestClient.Builder builder = RestClient.builder().requestFactory(new SimpleClientHttpRequestFactory());
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();

        NominatimLocationService service = new NominatimLocationService(
                builder,
                "https://nominatim.openstreetmap.org"
        );

        server.expect(requestTo("https://nominatim.openstreetmap.org/reverse?lat=18.5204&lon=73.8567&format=json"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess("""
                        {
                          "address": {
                            "suburb": "Shivajinagar",
                            "city": "Pune",
                            "state": "Maharashtra",
                            "country": "India"
                          }
                        }
                        """, MediaType.APPLICATION_JSON));

        Optional<ResolvedLocation> first = service.resolveCoordinates(18.5204, 73.8567);
        Optional<ResolvedLocation> second = service.resolveCoordinates(18.5204, 73.8567);

        assertThat(first).isPresent();
        assertThat(first.get().area()).isEqualTo("Shivajinagar");
        assertThat(first.get().city()).isEqualTo("Pune");
        assertThat(first.get().state()).isEqualTo("Maharashtra");
        assertThat(first.get().country()).isEqualTo("India");
        assertThat(first.get().formatted()).isEqualTo("Shivajinagar, Pune, Maharashtra, India");
        assertThat(second).isEqualTo(first);

        server.verify();
    }

    @Test
    void returnsEmptyOptionalWhenUpstreamFails() {
        RestClient.Builder builder = RestClient.builder().requestFactory(new SimpleClientHttpRequestFactory());
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();

        NominatimLocationService service = new NominatimLocationService(
                builder,
                "https://nominatim.openstreetmap.org"
        );

        server.expect(requestTo("https://nominatim.openstreetmap.org/reverse?lat=18.5204&lon=73.8567&format=json"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withServerError());

        Optional<ResolvedLocation> result = service.resolveCoordinates(18.5204, 73.8567);

        assertThat(result).isEmpty();
        server.verify();
    }
}
