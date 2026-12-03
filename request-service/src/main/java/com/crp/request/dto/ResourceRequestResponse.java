package com.crp.request.dto;

import com.crp.request.entity.RequestStatus;
import com.crp.request.entity.ResourceRequest;

import java.time.Instant;

public record ResourceRequestResponse(
        Long id,
        String reference,
        Long organizationId,
        String organizationName,
        Long donationId,
        int quantity,
        Long reservationId,
        RequestStatus status,
        String failureReason,
        String notes,
        Instant createdAt,
        Instant updatedAt
) {
    public static ResourceRequestResponse from(ResourceRequest r) {
        return new ResourceRequestResponse(r.getId(), r.getReference(), r.getOrganization().getId(),
                r.getOrganization().getName(), r.getDonationId(), r.getQuantity(), r.getReservationId(),
                r.getStatus(), r.getFailureReason(), r.getNotes(), r.getCreatedAt(), r.getUpdatedAt());
    }
}
