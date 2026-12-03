package com.crp.request.client;

import java.time.Instant;

/** The part of Inventory Service's reservation response that Request Service cares about. */
public record InventoryReservationResult(
        Long id,
        Long donationId,
        String requestReference,
        String recipientName,
        int quantity,
        String status,
        Instant createdAt,
        Instant updatedAt
) {
}
