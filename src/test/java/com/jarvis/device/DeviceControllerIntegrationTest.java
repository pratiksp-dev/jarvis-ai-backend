package com.jarvis.device;

import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class DeviceControllerIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void registersUpdatesAndRetrievesDeviceIdempotently() throws Exception {
        String uid = "f47ac10b-58cc-4372-a567-0e02b2c3d479";
        String initialPayload = """
                {
                  "deviceUid": "%s",
                  "deviceName": "Work Laptop",
                  "deviceType": "WINDOWS_PWA"
                }
                """.formatted(uid);

        MvcResult firstResult = mockMvc.perform(post("/api/v1/devices/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(initialPayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.deviceUid").value(uid))
                .andExpect(jsonPath("$.deviceName").value("Work Laptop"))
                .andReturn();

        JsonNode firstJson = objectMapper.readTree(firstResult.getResponse().getContentAsString());
        long deviceId = firstJson.get("id").asLong();

        String updatePayload = """
                {
                  "deviceUid": "%s",
                  "deviceName": "Home Laptop",
                  "deviceType": "WINDOWS_PWA"
                }
                """.formatted(uid.toUpperCase());

        mockMvc.perform(post("/api/v1/devices/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(updatePayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(deviceId))
                .andExpect(jsonPath("$.deviceName").value("Home Laptop"));

        mockMvc.perform(get("/api/v1/devices/{uid}", uid))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.deviceName").value("Home Laptop"));

        mockMvc.perform(get("/api/v1/devices"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].deviceUid", hasItem(uid)));
    }

    @Test
    void rejectsInvalidDeviceRegistrationWithStructuredApiError() throws Exception {
        String invalidPayload = """
                {
                  "deviceUid": "not-a-uuid",
                  "deviceName": "",
                  "deviceType": "WINDOWS_PWA"
                }
                """;

        mockMvc.perform(post("/api/v1/devices/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(invalidPayload))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("Validation failed"))
                .andExpect(jsonPath("$.fieldErrors[*].field", hasItem("deviceUid")))
                .andExpect(jsonPath("$.fieldErrors[*].field", hasItem("deviceName")));
    }

    @Test
    void returns404ApiErrorForUnknownDevice() throws Exception {
        mockMvc.perform(get("/api/v1/devices/{uid}", "00000000-0000-4000-8000-000000000000"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.error").value("Not Found"));
    }

    @Test
    void returns400ApiErrorForMalformedJson() throws Exception {
        mockMvc.perform(post("/api/v1/devices/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{invalid-json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("Malformed request payload"));
    }
}
