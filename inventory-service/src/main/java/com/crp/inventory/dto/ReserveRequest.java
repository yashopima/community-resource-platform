package com.crp.inventory.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

/** Request body for POST /api/donations/{donationId}/reservations. */
public record ReserveRequest(
        @NotBlank @Size(max = 100)
        @Schema(description = "Caller-chosen unique key. Re-sending the same key never reserves twice (idempotency).",
                example = "5f1c1d0e-2a77-4d0a-9d3b-0d6a2f0a9b11")
        String requestReference,

        @NotBlank @Size(max = 150) @Schema(example = "Hope Foundation")
        String recipientName,

        @NotNull @Positive @Schema(example = "10")
        Integer quantity
) {
}
