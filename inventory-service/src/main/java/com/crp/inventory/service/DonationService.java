package com.crp.inventory.service;

import com.crp.inventory.dto.CreateDonationRequest;
import com.crp.inventory.dto.DonationResponse;
import com.crp.inventory.dto.PageResponse;
import com.crp.inventory.dto.UpdateDonationRequest;
import com.crp.inventory.entity.Donation;
import com.crp.inventory.entity.DonationCategory;
import com.crp.inventory.exception.DonationNotAvailableException;
import com.crp.inventory.exception.InvalidDonationException;
import com.crp.inventory.exception.ResourceNotFoundException;
import com.crp.inventory.repository.DonationRepository;
import com.crp.inventory.repository.DonationSpecifications;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;

/**
 * Business logic for creating, reading, updating and withdrawing donation listings.
 * Stock changes caused by reservations live in {@link ReservationService}.
 */
@Service
public class DonationService {

    private static final Logger log = LoggerFactory.getLogger(DonationService.class);
    private static final int MAX_PAGE_SIZE = 100;

    private final DonationRepository donationRepository;
    private final Clock clock;

    public DonationService(DonationRepository donationRepository, Clock clock) {
        this.donationRepository = donationRepository;
        this.clock = clock;
    }

    @Transactional
    public DonationResponse createDonation(CreateDonationRequest request) {
        Instant now = clock.instant();
        validateDates(request.category(), request.expiryDate(), request.collectionDeadline(), now);

        Donation donation = new Donation();
        donation.setTitle(request.title());
        donation.setDescription(request.description());
        donation.setCategory(request.category());
        donation.setDonorName(request.donorName());
        donation.setDonorEmail(request.donorEmail());
        donation.setDonorPhone(request.donorPhone());
        donation.setUnit(request.unit());
        donation.setCity(request.city());
        donation.setArea(request.area());
        donation.setAddressLine(request.addressLine());
        donation.setLatitude(request.latitude());
        donation.setLongitude(request.longitude());
        donation.setExpiryDate(request.expiryDate());
        donation.setCollectionDeadline(request.collectionDeadline());
        donation.setCreatedAt(now);
        // Initial stock is the only time stock is written through the entity.
        donation.initializeStock(request.quantity());

        Donation saved = donationRepository.save(donation);
        log.info("Created donation id={} category={} quantity={} {}", saved.getId(), saved.getCategory(),
                saved.getTotalQuantity(), saved.getUnit());
        return DonationResponse.from(saved, now);
    }

    @Transactional(readOnly = true)
    public DonationResponse getDonation(Long id) {
        return DonationResponse.from(findDonation(id), clock.instant());
    }

    /**
     * Lists donations, newest first.
     *
     * @param availableOnly when true (the default in the API) only donations that can be reserved right now
     *                      are returned: stock left, not withdrawn, not past the collection deadline, not expired.
     */
    @Transactional(readOnly = true)
    public PageResponse<DonationResponse> listDonations(DonationCategory category, String city, String area,
                                                        boolean availableOnly, int page, int size) {
        Instant now = clock.instant();

        // Start with "match everything", then AND in only the filters the caller supplied.
        Specification<Donation> spec = (root, query, cb) -> cb.conjunction();
        if (category != null) {
            spec = spec.and(DonationSpecifications.hasCategory(category));
        }
        if (city != null && !city.isBlank()) {
            spec = spec.and(DonationSpecifications.inCity(city));
        }
        if (area != null && !area.isBlank()) {
            spec = spec.and(DonationSpecifications.inArea(area));
        }
        if (availableOnly) {
            spec = spec.and(DonationSpecifications.reservableAt(now));
        }

        int safePage = Math.max(page, 0);
        int safeSize = Math.min(Math.max(size, 1), MAX_PAGE_SIZE);
        PageRequest pageRequest = PageRequest.of(safePage, safeSize, Sort.by(Sort.Direction.DESC, "createdAt"));

        Page<DonationResponse> result = donationRepository.findAll(spec, pageRequest)
                .map(d -> DonationResponse.from(d, now));
        return PageResponse.from(result);
    }

    /**
     * Updates descriptive fields only. Category, unit and quantity are intentionally not editable:
     * stock belongs to the reservation logic.
     */
    @Transactional
    public DonationResponse updateDonation(Long id, UpdateDonationRequest request) {
        Instant now = clock.instant();
        Donation donation = findDonation(id);
        validateDates(donation.getCategory(), request.expiryDate(), request.collectionDeadline(), now);

        donation.setTitle(request.title());
        donation.setDescription(request.description());
        donation.setDonorName(request.donorName());
        donation.setDonorEmail(request.donorEmail());
        donation.setDonorPhone(request.donorPhone());
        donation.setCity(request.city());
        donation.setArea(request.area());
        donation.setAddressLine(request.addressLine());
        donation.setLatitude(request.latitude());
        donation.setLongitude(request.longitude());
        donation.setExpiryDate(request.expiryDate());
        donation.setCollectionDeadline(request.collectionDeadline());
        // No explicit save(): the entity is managed, so Hibernate writes the changed columns at commit.
        // @DynamicUpdate guarantees that only those columns (never the stock columns) are written.
        log.info("Updated donation id={}", id);
        return DonationResponse.from(donation, now);
    }

    /** Donor withdraws a listing. Not allowed while reservations are still pending (RESERVED). */
    @Transactional
    public DonationResponse withdrawDonation(Long id) {
        int updated = donationRepository.withdraw(id);   // atomic: only succeeds if reservedQuantity = 0
        Donation donation = findDonation(id);            // 404 if it does not exist
        if (updated == 0) {
            throw new DonationNotAvailableException("Donation " + id + " still has " + donation.getReservedQuantity()
                    + " reserved " + donation.getUnit() + "; confirm or cancel those reservations before withdrawing.");
        }
        log.info("Withdrew donation id={}", id);
        return DonationResponse.from(donation, clock.instant());
    }

    private Donation findDonation(Long id) {
        return donationRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Donation " + id + " not found"));
    }

    /** Date rules that bean validation alone cannot express. */
    private void validateDates(DonationCategory category, Instant expiryDate, Instant collectionDeadline, Instant now) {
        if (category == DonationCategory.FOOD && expiryDate == null) {
            throw new InvalidDonationException("expiryDate is required for FOOD donations");
        }
        if (!collectionDeadline.isAfter(now)) {
            throw new InvalidDonationException("collectionDeadline must be in the future");
        }
        if (expiryDate != null && !expiryDate.isAfter(now)) {
            throw new InvalidDonationException("expiryDate must be in the future");
        }
    }
}
