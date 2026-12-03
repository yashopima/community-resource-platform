package com.crp.inventory.service;

import com.crp.inventory.dto.ReservationEvent;
import com.crp.inventory.dto.ReservationEventType;
import com.crp.inventory.dto.ReservationResponse;
import com.crp.inventory.dto.ReserveRequest;
import com.crp.inventory.entity.Donation;
import com.crp.inventory.entity.DonationCategory;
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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests for the business rules in ReservationService.
 * Repositories are mocked, so these tests check the service's DECISIONS, not the SQL.
 * (The SQL itself, including concurrency, is tested in ReservationIntegrationTest.)
 */
@ExtendWith(MockitoExtension.class)
class ReservationServiceTest {

    private static final Instant NOW = Instant.parse("2026-11-14T10:00:00Z");

    @Mock
    private DonationRepository donationRepository;
    @Mock
    private ReservationRepository reservationRepository;
    @Mock
    private ApplicationEventPublisher eventPublisher;

    private ReservationService service;

    @BeforeEach
    void setUp() {
        service = new ReservationService(donationRepository, reservationRepository, eventPublisher,
                Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private Donation donation(int quantity, Instant collectionDeadline, Instant expiryDate) {
        Donation d = new Donation();
        d.setTitle("Cooked rice");
        d.setCategory(DonationCategory.FOOD);
        d.setDonorName("College Canteen");
        d.setDonorEmail("canteen@example.org");
        d.setUnit("kg");
        d.setCity("Bengaluru");
        d.setArea("Koramangala");
        d.setCollectionDeadline(collectionDeadline);
        d.setExpiryDate(expiryDate);
        d.initializeStock(quantity);
        ReflectionTestUtils.setField(d, "id", 1L);
        return d;
    }

    private Donation validDonation(int quantity) {
        return donation(quantity, NOW.plus(Duration.ofDays(1)), NOW.plus(Duration.ofDays(2)));
    }

    private Reservation reservation(ReservationStatus status) {
        Reservation r = new Reservation(1L, "ref-1", "Hope Foundation", 5, NOW);
        ReflectionTestUtils.setField(r, "id", 10L);
        ReflectionTestUtils.setField(r, "status", status);
        return r;
    }

    // ---------------------------------------------------------------- reserve

    @Test
    void reserve_succeedsAndPublishesCreatedEvent() {
        when(reservationRepository.findByRequestReference("ref-1")).thenReturn(Optional.empty());
        when(donationRepository.findById(1L)).thenReturn(Optional.of(validDonation(10)));
        when(donationRepository.reserveStock(1L, 5, NOW)).thenReturn(1);
        when(reservationRepository.save(any(Reservation.class))).thenAnswer(inv -> inv.getArgument(0));

        ReservationResponse response = service.reserve(1L, new ReserveRequest("ref-1", "Hope Foundation", 5));

        assertThat(response.status()).isEqualTo(ReservationStatus.RESERVED);
        assertThat(response.quantity()).isEqualTo(5);
        ArgumentCaptor<ReservationEvent> captor = ArgumentCaptor.forClass(ReservationEvent.class);
        verify(eventPublisher).publishEvent(captor.capture());
        assertThat(captor.getValue().eventType()).isEqualTo(ReservationEventType.RESERVATION_CREATED);
        assertThat(captor.getValue().eventId()).isNotBlank();
        assertThat(captor.getValue().recipientName()).isEqualTo("Hope Foundation");
    }

    @Test
    void reserve_insufficientStock_throwsAndSavesNothing() {
        when(reservationRepository.findByRequestReference("ref-1")).thenReturn(Optional.empty());
        when(donationRepository.findById(1L)).thenReturn(Optional.of(validDonation(2)));
        when(donationRepository.reserveStock(1L, 5, NOW)).thenReturn(0);   // the database refused

        assertThatThrownBy(() -> service.reserve(1L, new ReserveRequest("ref-1", "Hope Foundation", 5)))
                .isInstanceOf(InsufficientStockException.class)
                .hasMessageContaining("only 2 available");

        verify(reservationRepository, never()).save(any(Reservation.class));
        verifyNoInteractions(eventPublisher);
    }

    @Test
    void reserve_expiredByExpiryDate_throwsDonationExpired() {
        Donation expired = donation(10, NOW.plus(Duration.ofDays(1)), NOW.minus(Duration.ofHours(1)));
        when(reservationRepository.findByRequestReference("ref-1")).thenReturn(Optional.empty());
        when(donationRepository.findById(1L)).thenReturn(Optional.of(expired));
        when(donationRepository.reserveStock(1L, 1, NOW)).thenReturn(0);

        assertThatThrownBy(() -> service.reserve(1L, new ReserveRequest("ref-1", "NGO", 1)))
                .isInstanceOf(DonationExpiredException.class);
        verifyNoInteractions(eventPublisher);
    }

    @Test
    void reserve_collectionDeadlinePassed_throwsDonationExpired() {
        Donation late = donation(10, NOW.minus(Duration.ofMinutes(1)), null);
        when(reservationRepository.findByRequestReference("ref-1")).thenReturn(Optional.empty());
        when(donationRepository.findById(1L)).thenReturn(Optional.of(late));
        when(donationRepository.reserveStock(1L, 1, NOW)).thenReturn(0);

        assertThatThrownBy(() -> service.reserve(1L, new ReserveRequest("ref-1", "NGO", 1)))
                .isInstanceOf(DonationExpiredException.class);
    }

    @Test
    void reserve_withdrawnDonation_throwsNotAvailable() {
        Donation withdrawn = validDonation(10);
        ReflectionTestUtils.setField(withdrawn, "withdrawn", true);
        when(reservationRepository.findByRequestReference("ref-1")).thenReturn(Optional.empty());
        when(donationRepository.findById(1L)).thenReturn(Optional.of(withdrawn));
        when(donationRepository.reserveStock(1L, 1, NOW)).thenReturn(0);

        assertThatThrownBy(() -> service.reserve(1L, new ReserveRequest("ref-1", "NGO", 1)))
                .isInstanceOf(DonationNotAvailableException.class);
    }

    @Test
    void reserve_unknownDonation_throwsNotFoundWithoutTouchingStock() {
        when(reservationRepository.findByRequestReference("ref-1")).thenReturn(Optional.empty());
        when(donationRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.reserve(99L, new ReserveRequest("ref-1", "NGO", 1)))
                .isInstanceOf(ResourceNotFoundException.class);
        verify(donationRepository, never()).reserveStock(anyLong(), anyInt(), any(Instant.class));
    }

    @Test
    void reserve_sameReferenceAndSameRequest_isIdempotentReplay() {
        when(reservationRepository.findByRequestReference("ref-1"))
                .thenReturn(Optional.of(reservation(ReservationStatus.RESERVED)));

        ReservationResponse response = service.reserve(1L, new ReserveRequest("ref-1", "Hope Foundation", 5));

        assertThat(response.id()).isEqualTo(10L);
        verifyNoInteractions(donationRepository);   // no second stock deduction
        verifyNoInteractions(eventPublisher);       // and no duplicate event
    }

    @Test
    void reserve_sameReferenceDifferentQuantity_isConflict() {
        when(reservationRepository.findByRequestReference("ref-1"))
                .thenReturn(Optional.of(reservation(ReservationStatus.RESERVED)));

        assertThatThrownBy(() -> service.reserve(1L, new ReserveRequest("ref-1", "Hope Foundation", 7)))
                .isInstanceOf(DuplicateReservationException.class);
    }

    // ------------------------------------------------------ confirm / cancel

    @Test
    void confirm_consumesReservedStockAndPublishesConfirmedEvent() {
        when(reservationRepository.findById(10L)).thenReturn(Optional.of(reservation(ReservationStatus.RESERVED)));
        when(reservationRepository.transition(10L, ReservationStatus.RESERVED, ReservationStatus.CONFIRMED, NOW)).thenReturn(1);
        when(donationRepository.confirmReservedStock(1L, 5)).thenReturn(1);
        when(donationRepository.findById(1L)).thenReturn(Optional.of(validDonation(10)));

        service.confirm(10L);

        ArgumentCaptor<ReservationEvent> captor = ArgumentCaptor.forClass(ReservationEvent.class);
        verify(eventPublisher).publishEvent(captor.capture());
        assertThat(captor.getValue().eventType()).isEqualTo(ReservationEventType.RESERVATION_CONFIRMED);
    }

    @Test
    void cancel_releasesStockAndPublishesCancelledEvent() {
        when(reservationRepository.findById(10L)).thenReturn(Optional.of(reservation(ReservationStatus.RESERVED)));
        when(reservationRepository.transition(10L, ReservationStatus.RESERVED, ReservationStatus.CANCELLED, NOW)).thenReturn(1);
        when(donationRepository.releaseReservedStock(1L, 5)).thenReturn(1);
        when(donationRepository.findById(1L)).thenReturn(Optional.of(validDonation(10)));

        service.cancel(10L);

        verify(donationRepository).releaseReservedStock(1L, 5);
        ArgumentCaptor<ReservationEvent> captor = ArgumentCaptor.forClass(ReservationEvent.class);
        verify(eventPublisher).publishEvent(captor.capture());
        assertThat(captor.getValue().eventType()).isEqualTo(ReservationEventType.RESERVATION_CANCELLED);
    }

    @Test
    void confirm_alreadyConfirmed_isIdempotent() {
        when(reservationRepository.findById(10L)).thenReturn(Optional.of(reservation(ReservationStatus.CONFIRMED)));
        when(reservationRepository.transition(10L, ReservationStatus.RESERVED, ReservationStatus.CONFIRMED, NOW)).thenReturn(0);

        ReservationResponse response = service.confirm(10L);

        assertThat(response.status()).isEqualTo(ReservationStatus.CONFIRMED);
        verifyNoInteractions(donationRepository);
        verifyNoInteractions(eventPublisher);
    }

    @Test
    void confirm_alreadyCancelled_isConflict() {
        when(reservationRepository.findById(10L)).thenReturn(Optional.of(reservation(ReservationStatus.CANCELLED)));
        when(reservationRepository.transition(10L, ReservationStatus.RESERVED, ReservationStatus.CONFIRMED, NOW)).thenReturn(0);

        assertThatThrownBy(() -> service.confirm(10L)).isInstanceOf(InvalidReservationStateException.class);
    }
}
