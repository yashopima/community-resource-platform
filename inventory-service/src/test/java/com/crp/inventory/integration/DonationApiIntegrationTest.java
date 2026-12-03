package com.crp.inventory.integration;

import com.crp.inventory.messaging.ReservationEventPublisher;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.time.Duration;
import java.time.Instant;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** End-to-end HTTP tests: JSON in, status codes and JSON out. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class DonationApiIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private ReservationEventPublisher publisher;

    private String donationJson(String category, int quantity, boolean withExpiry) {
        String expiry = withExpiry ? "\"expiryDate\": \"" + Instant.now().plus(Duration.ofDays(2)) + "\"," : "";
        return """
                {
                  "title": "Cooked rice",
                  "category": "%s",
                  "donorName": "College Canteen",
                  "donorEmail": "canteen@example.org",
                  "unit": "kg",
                  "quantity": %d,
                  "city": "Bengaluru",
                  "area": "Koramangala",
                  %s
                  "collectionDeadline": "%s"
                }
                """.formatted(category, quantity, expiry, Instant.now().plus(Duration.ofDays(1)));
    }

    private long createDonation(String category, int quantity) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/donations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(donationJson(category, quantity, true)))
                .andExpect(status().isCreated())
                .andReturn();
        Matcher m = Pattern.compile("\"id\":(\\d+)").matcher(result.getResponse().getContentAsString());
        if (!m.find()) {
            throw new IllegalStateException("No id in response");
        }
        return Long.parseLong(m.group(1));
    }

    @Test
    void createAndFetchDonation() throws Exception {
        long id = createDonation("FOOD", 12);

        mockMvc.perform(get("/api/donations/" + id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.availableQuantity").value(12))
                .andExpect(jsonPath("$.status").value("AVAILABLE"));
    }

    @Test
    void foodWithoutExpiry_returns400() throws Exception {
        mockMvc.perform(post("/api/donations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(donationJson("FOOD", 5, false)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("expiryDate is required for FOOD donations"));
    }

    @Test
    void invalidBody_returns400WithFieldErrors() throws Exception {
        mockMvc.perform(post("/api/donations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\": \"\", \"quantity\": -1}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.validationErrors.title").exists())
                .andExpect(jsonPath("$.validationErrors.quantity").exists());
    }

    @Test
    void unknownDonation_returns404() throws Exception {
        mockMvc.perform(get("/api/donations/999999"))
                .andExpect(status().isNotFound());
    }

    @Test
    void reserveMoreThanAvailable_returns409() throws Exception {
        long id = createDonation("FOOD", 5);

        mockMvc.perform(post("/api/donations/" + id + "/reservations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"requestReference\":\"api-ref-1\",\"recipientName\":\"NGO\",\"quantity\":6}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(containsString("only 5 available")));
    }

    @Test
    void reserveWithinStock_returns201AndReducesAvailability() throws Exception {
        long id = createDonation("FOOD", 5);

        mockMvc.perform(post("/api/donations/" + id + "/reservations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"requestReference\":\"api-ref-2\",\"recipientName\":\"NGO\",\"quantity\":5}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("RESERVED"));

        mockMvc.perform(get("/api/donations/" + id))
                .andExpect(jsonPath("$.availableQuantity").value(0))
                .andExpect(jsonPath("$.status").value("FULLY_RESERVED"));
    }

    @Test
    void list_filtersByCategoryAndCity() throws Exception {
        createDonation("BOOKS", 3);

        mockMvc.perform(get("/api/donations").param("category", "BOOKS").param("city", "bengaluru"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].category").value("BOOKS"));
    }

    @Test
    void invalidCategoryParameter_returns400() throws Exception {
        mockMvc.perform(get("/api/donations").param("category", "SPACESHIPS"))
                .andExpect(status().isBadRequest());
    }
}
