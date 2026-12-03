package com.crp.inventory.dto;

import com.crp.inventory.entity.Reservation;
import com.crp.inventory.entity.ReservationStatus;

import java.time.Instant;

public record ReservationResponse(
        Long id,
        Long donationId,
        String requestReference,
        String recipientName,
        int quantity,
        ReservationStatus status,
        Instant createdAt,
        Instant updatedAt
) {
    public static ReservationResponse from(Reservation r) {
        return new ReservationResponse(r.getId(), r.getDonationId(), r.getRequestReference(),
                r.getRecipientName(), r.getQuantity(), r.getStatus(), r.getCreatedAt(), r.getUpdatedAt());
    }
}
