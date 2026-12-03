package com.crp.request.dto;

import com.crp.request.entity.Organization;
import com.crp.request.entity.OrganizationType;

import java.time.Instant;

public record OrganizationResponse(
        Long id,
        String name,
        OrganizationType type,
        String contactPerson,
        String email,
        String phone,
        String city,
        String area,
        String addressLine,
        Instant createdAt
) {
    public static OrganizationResponse from(Organization o) {
        return new OrganizationResponse(o.getId(), o.getName(), o.getType(), o.getContactPerson(), o.getEmail(),
                o.getPhone(), o.getCity(), o.getArea(), o.getAddressLine(), o.getCreatedAt());
    }
}
