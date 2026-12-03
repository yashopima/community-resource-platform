package com.crp.request.repository;

import com.crp.request.entity.RequestStatus;
import com.crp.request.entity.ResourceRequest;
import org.springframework.data.jpa.domain.Specification;

/** Optional filters for "list requests"; the service ANDs together only the ones supplied. */
public final class ResourceRequestSpecifications {

    private ResourceRequestSpecifications() {
    }

    public static Specification<ResourceRequest> forOrganization(Long organizationId) {
        return (root, query, cb) -> cb.equal(root.get("organization").get("id"), organizationId);
    }

    public static Specification<ResourceRequest> forDonation(Long donationId) {
        return (root, query, cb) -> cb.equal(root.get("donationId"), donationId);
    }

    public static Specification<ResourceRequest> withStatus(RequestStatus status) {
        return (root, query, cb) -> cb.equal(root.get("status"), status);
    }
}
