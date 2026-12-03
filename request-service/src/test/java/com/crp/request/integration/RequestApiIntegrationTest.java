package com.crp.request.integration;

import com.crp.request.client.InventoryClient;
import com.crp.request.client.InventoryReservationPayload;
import com.crp.request.client.InventoryReservationResult;
import com.crp.request.exception.InventoryRejectedException;
import com.crp.request.exception.InventoryUnavailableException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.time.Instant;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * HTTP-level tests with a real database (H2) and a MOCK Inventory Service client.
 * They check validation, status codes, persistence and the REJECTED / 503 paths.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class RequestApiIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private InventoryClient inventoryClient;

    private long registerOrganization() throws Exception {
        String email = "org-" + UUID.randomUUID() + "@example.org";
        MvcResult result = mockMvc.perform(post("/api/organizations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Hope Foundation","type":"NGO","contactPerson":"Asha Rao",
                                 "email":"%s","city":"Bengaluru","area":"Koramangala"}
                                """.formatted(email)))
                .andExpect(status().isCreated())
                .andReturn();
        return extractId(result);
    }

    private long extractId(MvcResult result) throws Exception {
        Matcher m = Pattern.compile("\"id\":(\\d+)").matcher(result.getResponse().getContentAsString());
        if (!m.find()) {
            throw new IllegalStateException("No id in response");
        }
        return Long.parseLong(m.group(1));
    }

    private InventoryReservationResult reservation(long id) {
        return new InventoryReservationResult(id, 1L, "ref", "Hope Foundation", 5, "RESERVED", Instant.now(), Instant.now());
    }

    private String requestJson(long organizationId, int quantity) {
        return "{\"organizationId\":" + organizationId + ",\"donationId\":1,\"quantity\":" + quantity + "}";
    }

    @Test
    void duplicateOrganizationEmail_returns409() throws Exception {
        String body = """
                {"name":"Dup NGO","type":"NGO","contactPerson":"A","email":"dup@example.org","city":"B","area":"C"}
                """;
        mockMvc.perform(post("/api/organizations").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated());
        mockMvc.perform(post("/api/organizations").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isConflict());
    }

    @Test
    void invalidOrganization_returns400() throws Exception {
        mockMvc.perform(post("/api/organizations").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"\",\"email\":\"not-an-email\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.validationErrors.name").exists())
                .andExpect(jsonPath("$.validationErrors.email").exists());
    }

    @Test
    void createRequest_whenInventoryReserves_returnsReserved_thenConfirm() throws Exception {
        long orgId = registerOrganization();
        when(inventoryClient.reserve(anyLong(), any(InventoryReservationPayload.class))).thenReturn(reservation(77L));
        when(inventoryClient.confirm(77L)).thenReturn(reservation(77L));

        MvcResult created = mockMvc.perform(post("/api/requests")
                        .contentType(MediaType.APPLICATION_JSON).content(requestJson(orgId, 5)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("RESERVED"))
                .andExpect(jsonPath("$.reservationId").value(77))
                .andReturn();
        long requestId = extractId(created);

        mockMvc.perform(patch("/api/requests/" + requestId + "/status")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"CONFIRMED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONFIRMED"));

        mockMvc.perform(get("/api/requests/" + requestId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONFIRMED"));
    }

    @Test
    void createRequest_whenInventoryRejects_returnsRejectedWithReason() throws Exception {
        long orgId = registerOrganization();
        when(inventoryClient.reserve(anyLong(), any(InventoryReservationPayload.class)))
                .thenThrow(new InventoryRejectedException(409, "Requested 500 kg but only 2 available"));

        mockMvc.perform(post("/api/requests")
                        .contentType(MediaType.APPLICATION_JSON).content(requestJson(orgId, 500)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("REJECTED"))
                .andExpect(jsonPath("$.failureReason").value("Requested 500 kg but only 2 available"));
    }

    @Test
    void createRequest_whenInventoryDown_returns503AndRequestIsKeptPending() throws Exception {
        long orgId = registerOrganization();
        when(inventoryClient.reserve(anyLong(), any(InventoryReservationPayload.class)))
                .thenThrow(new InventoryUnavailableException("connection refused", new RuntimeException()));

        mockMvc.perform(post("/api/requests")
                        .contentType(MediaType.APPLICATION_JSON).content(requestJson(orgId, 5)))
                .andExpect(status().isServiceUnavailable());

        mockMvc.perform(get("/api/requests").param("organizationId", String.valueOf(orgId)).param("status", "PENDING"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1));
    }

    @Test
    void createRequest_forUnknownOrganization_returns404() throws Exception {
        mockMvc.perform(post("/api/requests")
                        .contentType(MediaType.APPLICATION_JSON).content(requestJson(987654, 5)))
                .andExpect(status().isNotFound());
    }

    @Test
    void confirmingARejectedRequest_returns409() throws Exception {
        long orgId = registerOrganization();
        when(inventoryClient.reserve(anyLong(), any(InventoryReservationPayload.class)))
                .thenThrow(new InventoryRejectedException(409, "no stock"));
        MvcResult created = mockMvc.perform(post("/api/requests")
                        .contentType(MediaType.APPLICATION_JSON).content(requestJson(orgId, 5)))
                .andExpect(status().isCreated()).andReturn();

        mockMvc.perform(patch("/api/requests/" + extractId(created) + "/status")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"CONFIRMED\"}"))
                .andExpect(status().isConflict());
    }
}
