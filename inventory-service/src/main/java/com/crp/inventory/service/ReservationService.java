package com.crp.inventory.service;

import com.crp.inventory.dto.ReservationEvent;
import com.crp.inventory.dto.ReservationEventType;
import com.crp.inventory.dto.ReservationResponse;
import com.crp.inventory.dto.ReserveRequest;
import com.crp.inventory.entity.Donation;
import com.crp.inventory.entity.Reservation;
import com.crp.inventory.entity.ReservationStatus;
import com.crp.inventory.exception.DonationExpiredException;
import com.crp.inventory.exception.DonationNotAvailableException;
import com.crp.inventory.exception.DuplicateReservationException;
import com.crp.inventory.exception.InsufficientStockException;
import com.crp.inventory.exception.InvalidReservationStateException;
import com.crp.inventory.exception.ResourceNotFoundException;
import com.crp.inventory.repository.DonationRepository;
import com.crp.inventory.repository.ReservationRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/**
 * The heart of the system: reserving, confirming and cancelling stock.
 *
 * HOW OVER-ALLOCATION IS PREVENTED
 * --------------------------------
 * A naive implementation does:   read quantity -> check "enough?" in Java -> save new quantity.
 * With two simultaneous requests for the last 5 units, BOTH can read "5", both pass the check,
 * and both save - 10 units promised from a stock of 5.
 *
 * Instead we let the database do check-and-update in ONE statement:
 *
 *   UPDATE donations SET available = available - :q, reserved = reserved + :q
 *    WHERE id = :id AND available >= :q AND (not expired) AND (not withdrawn)
 *
 * The database locks the row for the duration of the update, so concurrent statements run one after
 * another and each one re-checks "available >= :q" against the latest committed value.
 * Rows changed = 1 -> we got the stock. Rows changed = 0 -> rule failed, nothing was changed.
 *
 * The stock update, the reservation row and the idempotency key are all written in ONE transaction:
 * if any step fails, everything rolls back together.
 */
@Service
public class ReservationService {

    private static final Logger log = LoggerFactory.getLogger(ReservationService.class);

    private final DonationRepository donationRepository;
    private final ReservationRepository reservationRepository;
    private final ApplicationEventPublisher eventPublisher;
    private final Clock clock;

    public ReservationService(DonationRepository donationRepository,
                              ReservationRepository reservationRepository,
                              ApplicationEventPublisher eventPublisher,
                              Clock clock) {
        this.donationRepository = donationRepository;
        this.reservationRepository = reservationRepository;
        this.eventPublisher = eventPublisher;
        this.clock = clock;
    }

    @Transactional
    public ReservationResponse reserve(Long donationId, ReserveRequest request) {
        Instant now = clock.instant();
        int quantity = request.quantity();

        // Step 1 - idempotency: a retry with the same requestReference must not reserve twice.
        Optional<Reservation> existing = reservationRepository.findByRequestReference(request.requestReference());
        if (existing.isPresent()) {
            return replayExisting(existing.get(), donationId, quantity);
        }

        // Step 2 - the donation must exist (gives a clean 404 rather than a confusing "0 rows updated").
        Donation donation = findDonation(donationId);

        // Step 3 - the atomic check-and-reserve (see class comment).
        int updatedRows = donationRepository.reserveStock(donationId, quantity, now);
        if (updatedRows == 0) {
            // Nothing changed. Re-read the donation only to explain WHY it failed.
            throw explainFailedReservation(donationId, quantity, now);
        }

        // Step 4 - record the reservation. The UNIQUE(request_reference) constraint is the last line of
        // defence: if two identical requests race past step 1, one insert fails, the whole transaction
        // (including the stock update above) rolls back, and the caller gets 409.
        Reservation reservation = reservationRepository.save(
                new Reservation(donationId, request.requestReference(), request.recipientName(), quantity, now));

        // Step 5 - announce it. Published to RabbitMQ only after this transaction commits.
        eventPublisher.publishEvent(buildEvent(ReservationEventType.RESERVATION_CREATED, reservation, donation, now));

        log.info("Reserved {} {} of donation {} (reservationId={}, ref={})",
                quantity, donation.getUnit(), donationId, reservation.getId(), request.requestReference());
        return ReservationResponse.from(reservation);
    }

    @Transactional(readOnly = true)
    public ReservationResponse getReservation(Long reservationId) {
        return ReservationResponse.from(findReservation(reservationId));
    }

    /** Collection happened: the held stock is permanently consumed. Repeating the call is harmless. */
    @Transactional
    public ReservationResponse confirm(Long reservationId) {
        return changeState(reservationId, ReservationStatus.CONFIRMED, ReservationEventType.RESERVATION_CONFIRMED);
    }

    /** Reservation abandoned: the held stock returns to "available". Repeating the call is harmless. */
    @Transactional
    public ReservationResponse cancel(Long reservationId) {
        return changeState(reservationId, ReservationStatus.CANCELLED, ReservationEventType.RESERVATION_CANCELLED);
    }

    /**
     * Shared logic for confirm/cancel. The status change is a guarded UPDATE ("... WHERE status = RESERVED"),
     * so if two callers race, exactly one of them performs the transition and adjusts the stock.
     */
    private ReservationResponse changeState(Long reservationId, ReservationStatus target, ReservationEventType eventType) {
        Reservation current = findReservation(reservationId);
        Instant now = clock.instant();

        int changed = reservationRepository.transition(reservationId, ReservationStatus.RESERVED, target, now);
        if (changed == 0) {
            // Not RESERVED any more. Either a repeat of the same operation (fine) or the opposite one (conflict).
            Reservation latest = findReservation(reservationId);
            if (latest.getStatus() == target) {
                log.info("Reservation {} is already {} - treating repeat call as success", reservationId, target);
                return ReservationResponse.from(latest);
            }
            throw new InvalidReservationStateException("Reservation " + reservationId + " is "
                    + latest.getStatus() + " and cannot become " + target);
        }

        int stockRows = (target == ReservationStatus.CONFIRMED)
                ? donationRepository.confirmReservedStock(current.getDonationId(), current.getQuantity())
                : donationRepository.releaseReservedStock(current.getDonationId(), current.getQuantity());
        if (stockRows != 1) {
            // Should be impossible. Throwing rolls back the status change so data cannot drift out of sync.
            throw new IllegalStateException("Stock accounting mismatch for reservation " + reservationId);
        }

        Donation donation = findDonation(current.getDonationId());
        Reservation latest = findReservation(reservationId);
        eventPublisher.publishEvent(buildEvent(eventType, latest, donation, now));

        log.info("Reservation {} -> {}", reservationId, target);
        return ReservationResponse.from(latest);
    }

    /** Same requestReference seen before: return the original result if it is the same request, else conflict. */
    private ReservationResponse replayExisting(Reservation existing, Long donationId, int quantity) {
        boolean sameRequest = existing.getDonationId().equals(donationId) && existing.getQuantity() == quantity;
        if (!sameRequest) {
            throw new DuplicateReservationException("requestReference '" + existing.getRequestReference()
                    + "' was already used for a different reservation");
        }
        log.info("Idempotent replay of reservation {} (ref={}) - no stock changed",
                existing.getId(), existing.getRequestReference());
        return ReservationResponse.from(existing);
    }

    /** Works out which business rule blocked a reservation, to return a precise error. */
    private RuntimeException explainFailedReservation(Long donationId, int requested, Instant now) {
        Donation donation = findDonation(donationId);
        if (donation.isWithdrawn()) {
            return new DonationNotAvailableException("Donation " + donationId + " has been withdrawn by the donor");
        }
        if (donation.isExpiredAt(now)) {
            return new DonationExpiredException("Donation " + donationId
                    + " has expired or its collection deadline has passed");
        }
        if (donation.getAvailableQuantity() < requested) {
            return new InsufficientStockException("Requested " + requested + " " + donation.getUnit()
                    + " but only " + donation.getAvailableQuantity() + " available");
        }
        // Stock changed between the failed UPDATE and this re-read (e.g. a cancellation freed units).
        return new DonationNotAvailableException("Donation " + donationId + " could not be reserved right now; please retry");
    }

    private ReservationEvent buildEvent(ReservationEventType type, Reservation reservation, Donation donation, Instant now) {
        return new ReservationEvent(
                UUID.randomUUID().toString(),   // eventId: lets consumers detect duplicate deliveries
                type,
                reservation.getId(),
                donation.getId(),
                donation.getTitle(),
                donation.getDonorName(),
                donation.getDonorEmail(),
                reservation.getRecipientName(),
                reservation.getQuantity(),
                donation.getUnit(),
                now);
    }

    private Donation findDonation(Long id) {
        return donationRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Donation " + id + " not found"));
    }

    private Reservation findReservation(Long id) {
        return reservationRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Reservation " + id + " not found"));
    }
}
