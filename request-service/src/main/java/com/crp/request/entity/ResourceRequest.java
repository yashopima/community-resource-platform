package com.crp.request.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import java.time.Instant;

/**
 * An organization's request for a quantity of one donation.
 *
 * - organization: a normal JPA relationship, because Organization lives in the SAME database (requests_db).
 * - donationId / reservationId: plain numbers that point into Inventory Service. There is deliberately NO
 *   foreign key or JPA relationship to them: that data belongs to another service's database.
 * - reference: a UUID generated here and sent to Inventory Service as the idempotency key.
 */
@Entity
@Table(name = "resource_requests",
        uniqueConstraints = @UniqueConstraint(name = "uk_request_reference", columnNames = "reference"),
        indexes = {
                @Index(name = "idx_request_organization", columnList = "organization_id"),
                @Index(name = "idx_request_status", columnList = "status"),
                @Index(name = "idx_request_donation", columnList = "donation_id")
        })
public class ResourceRequest {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, updatable = false, length = 64)
    private String reference;

    // Default fetch type for @ManyToOne is EAGER, which keeps this example free of lazy-loading problems.
    @ManyToOne(optional = false)
    @JoinColumn(name = "organization_id", nullable = false, updatable = false)
    private Organization organization;

    /** ID of the donation in Inventory Service (no foreign key - different database). */
    @Column(name = "donation_id", nullable = false, updatable = false)
    private Long donationId;

    @Column(nullable = false, updatable = false)
    private int quantity;

    /** ID of the reservation in Inventory Service, once one exists. */
    @Column(name = "reservation_id")
    private Long reservationId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private RequestStatus status;

    @Column(name = "failure_reason", length = 500)
    private String failureReason;

    @Column(length = 500)
    private String notes;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    /** Required by JPA. */
    protected ResourceRequest() {
    }

    public ResourceRequest(String reference, Organization organization, Long donationId, int quantity, String notes) {
        this.reference = reference;
        this.organization = organization;
        this.donationId = donationId;
        this.quantity = quantity;
        this.notes = notes;
        this.status = RequestStatus.PENDING;
    }

    @PrePersist
    void onCreate() {
        Instant now = Instant.now();
        this.createdAt = now;
        this.updatedAt = now;
    }

    @PreUpdate
    void onUpdate() {
        this.updatedAt = Instant.now();
    }

    // ---- state transitions: the only ways status changes ----
    public void markReserved(Long reservationId) {
        this.reservationId = reservationId;
        this.status = RequestStatus.RESERVED;
        this.failureReason = null;
    }

    public void markRejected(String reason) {
        this.status = RequestStatus.REJECTED;
        this.failureReason = reason != null && reason.length() > 500 ? reason.substring(0, 500) : reason;
    }

    public void markConfirmed() {
        this.status = RequestStatus.CONFIRMED;
    }

    public void markCancelled() {
        this.status = RequestStatus.CANCELLED;
    }

    public Long getId() { return id; }
    public String getReference() { return reference; }
    public Organization getOrganization() { return organization; }
    public Long getDonationId() { return donationId; }
    public int getQuantity() { return quantity; }
    public Long getReservationId() { return reservationId; }
    public RequestStatus getStatus() { return status; }
    public String getFailureReason() { return failureReason; }
    public String getNotes() { return notes; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
