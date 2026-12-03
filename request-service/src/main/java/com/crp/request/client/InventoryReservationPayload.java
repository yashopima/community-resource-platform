package com.crp.request.client;

/**
 * Body sent to Inventory Service: POST /api/donations/{id}/reservations.
 * This is Request Service's own copy of the REST contract - it does not share Java classes with Inventory Service.
 */
public record InventoryReservationPayload(String requestReference, String recipientName, int quantity) {
}
