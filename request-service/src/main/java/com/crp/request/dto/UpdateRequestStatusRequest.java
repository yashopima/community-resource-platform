package com.crp.request.dto;

import com.crp.request.entity.RequestStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

/** Request body for PATCH /api/requests/{id}/status. Allowed targets: CONFIRMED, CANCELLED. */
public record UpdateRequestStatusRequest(
        @NotNull @Schema(example = "CONFIRMED", allowableValues = {"CONFIRMED", "CANCELLED"})
        RequestStatus status
) {
}
