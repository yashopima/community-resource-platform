package com.crp.inventory.dto;

import java.time.Instant;

/**
 * The event published to RabbitMQ whenever a reservation changes. It is also used as the in-process
 * Spring event that triggers publishing after the database transaction commits.
 *
 * eventId is a UUID created together with the event. It is the key Notification Service uses to detect
 * duplicates: RabbitMQ gives "at-least-once" delivery, so the same event can arrive more than once.
 *
 * NOTE: this is the message CONTRACT. Notification Service has its own copy of this shape
 * (ReservationEventMessage). Services share a contract, not a Java library, so they stay independent.
 */
public record ReservationEvent(
        String eventId,
        ReservationEventType eventType,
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
