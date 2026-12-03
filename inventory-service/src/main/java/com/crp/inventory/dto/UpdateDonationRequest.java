package com.crp.inventory.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Future;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;

/**
 * Request body for PUT /api/donations/{id}.
 *
 * Deliberately does NOT contain category, unit or quantity. Stock is owned by the reservation
 * logic and must never be overwritten by a general-purpose "edit" request.
 */
public record UpdateDonationRequest(
        @NotBlank @Size(max = 150) String title,
        @Size(max = 1000) String description,
        @NotBlank @Size(max = 100) String donorName,
        @NotBlank @Email @Size(max = 150) String donorEmail,
        @Size(max = 20) String donorPhone,
        @NotBlank @Size(max = 100) String city,
        @NotBlank @Size(max = 100) String area,
        @Size(max = 255) String addressLine,
        @DecimalMin("-90.0") @DecimalMax("90.0") Double latitude,
        @DecimalMin("-180.0") @DecimalMax("180.0") Double longitude,
        @Future Instant expiryDate,
        @NotNull @Future Instant collectionDeadline
) {
}
