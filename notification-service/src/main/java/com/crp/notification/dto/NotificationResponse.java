package com.crp.notification.dto;

import com.crp.notification.entity.EventType;
import com.crp.notification.entity.NotificationEvent;
import com.crp.notification.entity.NotificationStatus;

import java.time.Instant;

public record NotificationResponse(
        Long id,
        String eventId,
        EventType eventType,
        Long reservationId,
        Long donationId,
        String recipientEmail,
        String message,
        NotificationStatus status,
        int attempts,
        String lastError,
        Instant eventOccurredAt,
        Instant receivedAt,
        Instant deliveredAt
) {
    public static NotificationResponse from(NotificationEvent n) {
        return new NotificationResponse(n.getId(), n.getEventId(), n.getEventType(), n.getReservationId(),
                n.getDonationId(), n.getRecipientEmail(), n.getMessage(), n.getStatus(), n.getAttempts(),
                n.getLastError(), n.getEventOccurredAt(), n.getReceivedAt(), n.getDeliveredAt());
    }
}
