package com.crp.request.dto;

import com.crp.request.entity.OrganizationType;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Request body for POST /api/organizations. */
public record RegisterOrganizationRequest(
        @NotBlank @Size(max = 150) @Schema(example = "Hope Foundation")
        String name,

        @NotNull @Schema(example = "NGO")
        OrganizationType type,

        @NotBlank @Size(max = 100) @Schema(example = "Asha Rao")
        String contactPerson,

        @NotBlank @Email @Size(max = 150) @Schema(example = "contact@hopefoundation.example")
        String email,

        @Size(max = 20) @Schema(example = "+91-9811111111")
        String phone,

        @NotBlank @Size(max = 100) @Schema(example = "Bengaluru")
        String city,

        @NotBlank @Size(max = 100) @Schema(example = "Koramangala")
        String area,

        @Size(max = 255) @Schema(example = "12, 5th Cross")
        String addressLine
) {
}
