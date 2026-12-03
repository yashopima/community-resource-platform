package com.crp.inventory.dto;

import com.crp.inventory.entity.DonationCategory;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Future;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.time.Instant;

/** Request body for POST /api/donations. */
public record CreateDonationRequest(
        @NotBlank @Size(max = 150) @Schema(example = "Cooked rice and dal packets")
        String title,

        @Size(max = 1000) @Schema(example = "Vegetarian meals left over from a college fest")
        String description,

        @NotNull
        DonationCategory category,

        @NotBlank @Size(max = 100) @Schema(example = "St. Mary's College Canteen")
        String donorName,

        @NotBlank @Email @Size(max = 150) @Schema(example = "canteen@stmarys.example")
        String donorEmail,

        @Size(max = 20) @Schema(example = "+91-9800000000")
        String donorPhone,

        @NotBlank @Size(max = 30) @Schema(example = "meal packets")
        String unit,

        @NotNull @Positive @Schema(example = "50")
        Integer quantity,

        @NotBlank @Size(max = 100) @Schema(example = "Bengaluru")
        String city,

        @NotBlank @Size(max = 100) @Schema(example = "Koramangala")
        String area,

        @Size(max = 255) @Schema(example = "Gate 2, Block C")
        String addressLine,

        @DecimalMin("-90.0") @DecimalMax("90.0") @Schema(example = "12.9352")
        Double latitude,

        @DecimalMin("-180.0") @DecimalMax("180.0") @Schema(example = "77.6245")
        Double longitude,

        @Future @Schema(description = "ISO-8601 instant in UTC. Required for FOOD.", example = "2026-12-01T18:00:00Z")
        Instant expiryDate,

        @NotNull @Future @Schema(description = "ISO-8601 instant in UTC", example = "2026-12-01T16:00:00Z")
        Instant collectionDeadline
) {
}
