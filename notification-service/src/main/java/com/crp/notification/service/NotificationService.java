package com.crp.notification.service;

import com.crp.notification.dto.NotificationResponse;
import com.crp.notification.dto.PageResponse;
import com.crp.notification.dto.ReservationEventMessage;
import com.crp.notification.entity.EventType;
import com.crp.notification.entity.NotificationEvent;
import com.crp.notification.entity.NotificationStatus;
import com.crp.notification.exception.InvalidNotificationStateException;
import com.crp.notification.exception.ResourceNotFoundException;
import com.crp.notification.messaging.SimulatedNotificationSender;
import com.crp.notification.repository.NotificationEventRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;

/**
 * Business logic: record an event exactly once, then attempt delivery and track the outcome.
 *
 * Methods here are deliberately NOT @Transactional: each repository call commits by itself. That way
 * "recorded as PENDING" is saved even if the delivery step later fails, and a delivery failure is stored
 * as FAILED instead of being rolled back and lost.
 */
@Service
public class NotificationService {

    private static final Logger log = LoggerFactory.getLogger(NotificationService.class);
    private static final int MAX_PAGE_SIZE = 100;

    private final NotificationEventRepository repository;
    private final SimulatedNotificationSender sender;
    private final Clock clock;

    public NotificationService(NotificationEventRepository repository, SimulatedNotificationSender sender, Clock clock) {
        this.repository = repository;
        this.sender = sender;
        this.clock = clock;
    }

    /**
     * Idempotent: processing the same eventId any number of times creates exactly one record and one delivery.
     * Two layers of protection:
     *  1. existsByEventId  - cheap check that handles the normal "redelivered later" case;
     *  2. UNIQUE(event_id) - the real guarantee: if two consumers race past check 1, one INSERT fails.
     */
    public void handleReservationEvent(ReservationEventMessage event) {
        if (repository.existsByEventId(event.eventId())) {
            log.info("Duplicate event {} ignored (already processed)", event.eventId());
            return;
        }

        NotificationEvent notification = new NotificationEvent(
                event.eventId(), event.eventType(), event.reservationId(), event.donationId(),
                event.donationTitle(), event.donorEmail(), event.donorName(), buildMessage(event),
                event.occurredAt(), clock.instant());

        try {
            notification = repository.saveAndFlush(notification);
        } catch (DataIntegrityViolationException duplicate) {
            log.info("Duplicate event {} ignored (unique constraint)", event.eventId());
            return;
        }

        attemptDelivery(notification);
    }

    /** Re-attempts delivery of a FAILED notification (POST /api/notifications/{id}/retry). */
    public NotificationResponse retry(Long id) {
        NotificationEvent notification = findNotification(id);
        if (notification.getStatus() != NotificationStatus.FAILED) {
            throw new InvalidNotificationStateException(
                    "Only FAILED notifications can be retried; this one is " + notification.getStatus());
        }
        return NotificationResponse.from(attemptDelivery(notification));
    }

    public NotificationResponse getNotification(Long id) {
        return NotificationResponse.from(findNotification(id));
    }

    public PageResponse<NotificationResponse> listNotifications(NotificationStatus status, EventType eventType,
                                                                Long donationId, int page, int size) {
        Specification<NotificationEvent> spec = (root, query, cb) -> cb.conjunction();
        if (status != null) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("status"), status));
        }
        if (eventType != null) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("eventType"), eventType));
        }
        if (donationId != null) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("donationId"), donationId));
        }
        PageRequest pageRequest = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), MAX_PAGE_SIZE),
                Sort.by(Sort.Direction.DESC, "receivedAt"));
        return PageResponse.from(repository.findAll(spec, pageRequest).map(NotificationResponse::from));
    }

    private NotificationEvent attemptDelivery(NotificationEvent notification) {
        Instant now = clock.instant();
        try {
            sender.send(notification);
            notification.markSent(now);
        } catch (RuntimeException ex) {
            // A failed delivery is DATA (status FAILED), not a reason to reject the message: the event itself
            // was received and recorded successfully.
            log.warn("Delivery failed for event {}: {}", notification.getEventId(), ex.getMessage());
            notification.markFailed(ex.getMessage(), now);
        }
        return repository.save(notification);
    }

    private NotificationEvent findNotification(Long id) {
        return repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Notification " + id + " not found"));
    }

    /** Human-readable text. The donor is the addressee in every case. */
    static String buildMessage(ReservationEventMessage e) {
        String what = e.quantity() + " " + e.unit() + " of \"" + e.donationTitle() + "\"";
        return switch (e.eventType()) {
            case RESERVATION_CREATED -> "Hello " + e.donorName() + ", " + e.recipientName()
                    + " has reserved " + what + ". Please keep it ready for collection.";
            case RESERVATION_CONFIRMED -> "Hello " + e.donorName() + ", collection of " + what
                    + " by " + e.recipientName() + " has been confirmed. Thank you for donating!";
            case RESERVATION_CANCELLED -> "Hello " + e.donorName() + ", the reservation of " + what
                    + " by " + e.recipientName() + " was cancelled. The items are available again.";
        };
    }
}
