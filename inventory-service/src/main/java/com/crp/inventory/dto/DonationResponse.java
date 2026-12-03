package com.crp.inventory.dto;

import com.crp.inventory.entity.Donation;
import com.crp.inventory.entity.DonationCategory;
import com.crp.inventory.entity.DonationStatus;

import java.time.Instant;

/** Response body for donations. JPA entities are never returned directly. */
public record DonationResponse(
        Long id,
        String title,
        String description,
        DonationCategory category,
        DonationStatus status,
        String donorName,
        String donorEmail,
        String donorPhone,
        String unit,
        int totalQuantity,
        int availableQuantity,
        int reservedQuantity,
        String city,
        String area,
        String addressLine,
        Double latitude,
        Double longitude,
        Instant createdAt,
        Instant expiryDate,
        Instant collectionDeadline
) {
    public static DonationResponse from(Donation d, Instant now) {
        return new DonationResponse(
                d.getId(), d.getTitle(), d.getDescription(), d.getCategory(), d.statusAt(now),
                d.getDonorName(), d.getDonorEmail(), d.getDonorPhone(), d.getUnit(),
                d.getTotalQuantity(), d.getAvailableQuantity(), d.getReservedQuantity(),
                d.getCity(), d.getArea(), d.getAddressLine(), d.getLatitude(), d.getLongitude(),
                d.getCreatedAt(), d.getExpiryDate(), d.getCollectionDeadline());
    }
}
