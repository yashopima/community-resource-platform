package com.crp.request.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

/** Request body for POST /api/requests. */
public record CreateResourceRequest(
        @NotNull @Schema(description = "ID of a registered organization", example = "1")
        Long organizationId,

        @NotNull @Schema(description = "ID of the donation in Inventory Service", example = "1")
        Long donationId,

        @NotNull @Positive @Schema(example = "10")
        Integer quantity,

        @Size(max = 500) @Schema(example = "Needed for Sunday community kitchen")
        String notes
) {
}
