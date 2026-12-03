package com.crp.notification.dto;

import com.crp.notification.entity.EventType;

import java.time.Instant;

/**
 * Notification Service's own copy of the reservation event contract published by Inventory Service.
 * Field names must match the JSON produced by Inventory Service's ReservationEvent.
 */
public record ReservationEventMessage(
        String eventId,
        EventType eventType,
        Long reservationId,
        Long donationId,
        String donationTitle,
        String donorName,
        String donorEmail,
        String recipientName,
        int quantity,
        String unit,
        Instant occurredAt
) {
}
