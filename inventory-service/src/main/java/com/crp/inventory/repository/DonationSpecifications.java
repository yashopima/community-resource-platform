package com.crp.inventory.repository;

import com.crp.inventory.entity.Donation;
import com.crp.inventory.entity.DonationCategory;
import org.springframework.data.jpa.domain.Specification;

import java.time.Instant;
import java.util.Locale;

/**
 * Small reusable filter pieces for "list donations".
 * A Specification is a WHERE-clause fragment; DonationService combines only the ones the caller asked for.
 * This avoids the "(:param is null or column = :param)" query pattern, which behaves differently across databases.
 */
public final class DonationSpecifications {

    private DonationSpecifications() {
    }

    public static Specification<Donation> hasCategory(DonationCategory category) {
        return (root, query, cb) -> cb.equal(root.get("category"), category);
    }

    public static Specification<Donation> inCity(String city) {
        String normalized = city.trim().toLowerCase(Locale.ROOT);
        return (root, query, cb) -> cb.equal(cb.lower(root.<String>get("city")), normalized);
    }

    public static Specification<Donation> inArea(String area) {
        String normalized = area.trim().toLowerCase(Locale.ROOT);
        return (root, query, cb) -> cb.equal(cb.lower(root.<String>get("area")), normalized);
    }

    /**
     * Expiry-aware filter: only donations that could be reserved at {@code now}.
     * Mirrors the WHERE clause of DonationRepository.reserveStock(...) (apart from the requested quantity).
     */
    public static Specification<Donation> reservableAt(Instant now) {
        return (root, query, cb) -> cb.and(
                cb.isFalse(root.<Boolean>get("withdrawn")),
                cb.greaterThan(root.<Integer>get("availableQuantity"), 0),
                cb.greaterThan(root.<Instant>get("collectionDeadline"), now),
                cb.or(
                        cb.isNull(root.<Instant>get("expiryDate")),
                        cb.greaterThan(root.<Instant>get("expiryDate"), now)));
    }
}
