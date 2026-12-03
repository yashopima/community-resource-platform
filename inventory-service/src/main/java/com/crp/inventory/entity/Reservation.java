package com.crp.inventory.entity;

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
 * A quantity of a donation held for one requester.
 *
 * - requestReference is supplied by the caller (Request Service sends a UUID). The UNIQUE constraint
 *   makes reservation creation idempotent: if the caller retries after a timeout, it cannot
 *   accidentally reserve stock twice.
 * - donationId is a plain column (no JPA association) to keep the model simple and avoid lazy-loading
 *   surprises. The relationship is still real; see the index on donation_id.
 * - status/updatedAt have no setters: they change only through the guarded
 *   "UPDATE ... WHERE status = :expected" statement in ReservationRepository.transition(...).
 */
@Entity
@Table(name = "reservations",
        uniqueConstraints = @UniqueConstraint(name = "uk_reservation_request_reference", columnNames = "request_reference"),
        indexes = @Index(name = "idx_reservation_donation", columnList = "donation_id"))
public class Reservation {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "donation_id", nullable = false, updatable = false)
    private Long donationId;

    @Column(name = "request_reference", nullable = false, updatable = false, length = 100)
    private String requestReference;

    @Column(name = "recipient_name", nullable = false, updatable = false, length = 150)
    private String recipientName;

    @Column(nullable = false, updatable = false)
    private int quantity;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ReservationStatus status;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    /** Required by JPA. */
    protected Reservation() {
    }

    public Reservation(Long donationId, String requestReference, String recipientName, int quantity, Instant now) {
        this.donationId = donationId;
        this.requestReference = requestReference;
        this.recipientName = recipientName;
        this.quantity = quantity;
        this.status = ReservationStatus.RESERVED;
        this.createdAt = now;
        this.updatedAt = now;
    }

    public Long getId() { return id; }
    public Long getDonationId() { return donationId; }
    public String getRequestReference() { return requestReference; }
    public String getRecipientName() { return recipientName; }
    public int getQuantity() { return quantity; }
    public ReservationStatus getStatus() { return status; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
