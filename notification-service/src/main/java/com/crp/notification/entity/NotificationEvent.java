package com.crp.notification.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import java.time.Instant;

/**
 * One row per received reservation event.
 *
 * IDEMPOTENCY: UNIQUE(event_id). RabbitMQ guarantees at-least-once delivery, so the same event may arrive twice.
 * The second INSERT violates the constraint and is treated as "already processed". Using the database as the
 * judge works even when two consumer instances receive the duplicates at the same moment.
 */
@Entity
@Table(name = "notification_events",
        uniqueConstraints = @UniqueConstraint(name = "uk_notification_event_id", columnNames = "event_id"),
        indexes = {
                @Index(name = "idx_notification_status", columnList = "status"),
                @Index(name = "idx_notification_donation", columnList = "donation_id")
        })
public class NotificationEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "event_id", nullable = false, updatable = false, length = 64)
    private String eventId;

    @Enumerated(EnumType.STRING)
    @Column(name = "event_type", nullable = false, length = 30)
    private EventType eventType;

    @Column(name = "reservation_id")
    private Long reservationId;

    @Column(name = "donation_id")
    private Long donationId;

    @Column(name = "donation_title", length = 150)
    private String donationTitle;

    @Column(name = "recipient_email", nullable = false, length = 150)
    private String recipientEmail;

    @Column(name = "recipient_name", length = 150)
    private String recipientName;

    @Column(nullable = false, length = 600)
    private String message;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private NotificationStatus status;

    @Column(nullable = false)
    private int attempts;

    @Column(name = "last_error", length = 500)
    private String lastError;

    @Column(name = "event_occurred_at")
    private Instant eventOccurredAt;

    @Column(name = "received_at", nullable = false, updatable = false)
    private Instant receivedAt;

    @Column(name = "delivered_at")
    private Instant deliveredAt;

    /** Required by JPA. */
    protected NotificationEvent() {
    }

    public NotificationEvent(String eventId, EventType eventType, Long reservationId, Long donationId,
                             String donationTitle, String recipientEmail, String recipientName, String message,
                             Instant eventOccurredAt, Instant receivedAt) {
        this.eventId = eventId;
        this.eventType = eventType;
        this.reservationId = reservationId;
        this.donationId = donationId;
        this.donationTitle = donationTitle;
        this.recipientEmail = recipientEmail;
        this.recipientName = recipientName;
        this.message = message;
        this.eventOccurredAt = eventOccurredAt;
        this.receivedAt = receivedAt;
        this.status = NotificationStatus.PENDING;
        this.attempts = 0;
    }

    public void markSent(Instant now) {
        this.attempts++;
        this.status = NotificationStatus.SENT;
        this.deliveredAt = now;
        this.lastError = null;
    }

    public void markFailed(String error, Instant now) {
        this.attempts++;
        this.status = NotificationStatus.FAILED;
        this.lastError = error != null && error.length() > 500 ? error.substring(0, 500) : error;
    }

    public Long getId() { return id; }
    public String getEventId() { return eventId; }
    public EventType getEventType() { return eventType; }
    public Long getReservationId() { return reservationId; }
    public Long getDonationId() { return donationId; }
    public String getDonationTitle() { return donationTitle; }
    public String getRecipientEmail() { return recipientEmail; }
    public String getRecipientName() { return recipientName; }
    public String getMessage() { return message; }
    public NotificationStatus getStatus() { return status; }
    public int getAttempts() { return attempts; }
    public String getLastError() { return lastError; }
    public Instant getEventOccurredAt() { return eventOccurredAt; }
    public Instant getReceivedAt() { return receivedAt; }
    public Instant getDeliveredAt() { return deliveredAt; }
}
