package com.crp.request.client;

import com.crp.request.exception.InventoryRejectedException;
import com.crp.request.exception.InventoryUnavailableException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * The ONLY place in Request Service that talks to Inventory Service.
 *
 * It translates HTTP results into two kinds of Java exceptions, because the caller must react differently:
 *  - InventoryRejectedException   : Inventory answered with a 4xx = a definite "no" (not enough stock, expired, ...)
 *  - InventoryUnavailableException: timeout / connection refused / 5xx = we do NOT know if it worked
 *
 * The base URL (http://inventory-service:8081 in Docker Compose) comes from configuration, see RestClientConfig.
 */
@Component
public class InventoryClient {

    private static final Logger log = LoggerFactory.getLogger(InventoryClient.class);

    private final RestClient inventoryRestClient;
    private final ObjectMapper objectMapper;

    public InventoryClient(RestClient inventoryRestClient, ObjectMapper objectMapper) {
        this.inventoryRestClient = inventoryRestClient;
        this.objectMapper = objectMapper;
    }

    public InventoryReservationResult reserve(Long donationId, InventoryReservationPayload payload) {
        log.info("Calling Inventory Service: reserve {} of donation {} (ref={})",
                payload.quantity(), donationId, payload.requestReference());
        return execute(() -> inventoryRestClient.post()
                .uri("/api/donations/{donationId}/reservations", donationId)
                .contentType(MediaType.APPLICATION_JSON)
                .body(payload)
                .retrieve()
                .body(InventoryReservationResult.class));
    }

    public InventoryReservationResult confirm(Long reservationId) {
        log.info("Calling Inventory Service: confirm reservation {}", reservationId);
        return execute(() -> inventoryRestClient.post()
                .uri("/api/reservations/{id}/confirm", reservationId)
                .retrieve()
                .body(InventoryReservationResult.class));
    }

    public InventoryReservationResult cancel(Long reservationId) {
        log.info("Calling Inventory Service: cancel reservation {}", reservationId);
        return execute(() -> inventoryRestClient.post()
                .uri("/api/reservations/{id}/cancel", reservationId)
                .retrieve()
                .body(InventoryReservationResult.class));
    }

    /** Runs one HTTP call and converts failures into our two exception types. */
    private InventoryReservationResult execute(HttpCall call) {
        try {
            return call.run();
        } catch (HttpClientErrorException ex) {
            // 4xx: Inventory understood the request and refused it.
            throw new InventoryRejectedException(ex.getStatusCode().value(), extractMessage(ex));
        } catch (RestClientException ex) {
            // Everything else: connection refused, timeout, 5xx, unreadable response.
            throw new InventoryUnavailableException("Could not complete call to Inventory Service: " + ex.getMessage(), ex);
        }
    }

    /** Inventory's error bodies look like {"status":409,"message":"Requested 5 kg but only 2 available",...}. */
    private String extractMessage(HttpClientErrorException ex) {
        String body = ex.getResponseBodyAsString();
        try {
            JsonNode json = objectMapper.readTree(body);
            if (json != null && json.hasNonNull("message")) {
                return json.get("message").asText();
            }
        } catch (Exception ignored) {
            // fall through to the raw body
        }
        return body == null || body.isBlank() ? ex.getStatusText() : body;
    }

    @FunctionalInterface
    private interface HttpCall {
        InventoryReservationResult run();
    }
}
