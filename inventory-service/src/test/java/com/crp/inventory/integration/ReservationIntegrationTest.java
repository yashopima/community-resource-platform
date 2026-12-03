package com.crp.inventory.integration;

import com.crp.inventory.dto.ReserveRequest;
import com.crp.inventory.entity.Donation;
import com.crp.inventory.entity.DonationCategory;
import com.crp.inventory.entity.ReservationStatus;
import com.crp.inventory.exception.DonationExpiredException;
import com.crp.inventory.exception.InsufficientStockException;
import com.crp.inventory.messaging.ReservationEventPublisher;
import com.crp.inventory.repository.DonationRepository;
import com.crp.inventory.repository.ReservationRepository;
import com.crp.inventory.service.ReservationService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.test.context.ActiveProfiles;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Integration tests that run the REAL reservation SQL against a real (in-memory H2, MySQL mode) database.
 * RabbitMQ is not needed: the publisher bean is mocked.
 */
@SpringBootTest
@ActiveProfiles("test")
class ReservationIntegrationTest {

    @Autowired
    private ReservationService reservationService;
    @Autowired
    private DonationRepository donationRepository;
    @Autowired
    private ReservationRepository reservationRepository;

    @MockBean
    private ReservationEventPublisher publisher;   // keeps the tests independent of RabbitMQ

    private Donation saveDonation(int quantity, Instant collectionDeadline, Instant expiryDate) {
        Donation d = new Donation();
        d.setTitle("Test donation");
        d.setCategory(DonationCategory.FOOD);
        d.setDonorName("Donor");
        d.setDonorEmail("donor@example.org");
        d.setUnit("kg");
        d.setCity("Bengaluru");
        d.setArea("Koramangala");
        d.setCollectionDeadline(collectionDeadline);
        d.setExpiryDate(expiryDate);
        d.setCreatedAt(Instant.now());
        d.initializeStock(quantity);
        return donationRepository.save(d);
    }

    private Donation saveValidDonation(int quantity) {
        return saveDonation(quantity, Instant.now().plus(Duration.ofDays(1)), Instant.now().plus(Duration.ofDays(2)));
    }

    @Test
    void reserve_movesQuantityFromAvailableToReserved() {
        Donation donation = saveValidDonation(10);

        reservationService.reserve(donation.getId(), new ReserveRequest("it-ref-1", "NGO A", 4));

        Donation reloaded = donationRepository.findById(donation.getId()).orElseThrow();
        assertThat(reloaded.getAvailableQuantity()).isEqualTo(6);
        assertThat(reloaded.getReservedQuantity()).isEqualTo(4);
        assertThat(reloaded.getTotalQuantity()).isEqualTo(10);
    }

    @Test
    void reserve_moreThanAvailable_isRejectedAndStockUnchanged() {
        Donation donation = saveValidDonation(3);

        assertThatThrownBy(() -> reservationService.reserve(donation.getId(), new ReserveRequest("it-ref-2", "NGO A", 5)))
                .isInstanceOf(InsufficientStockException.class);

        Donation reloaded = donationRepository.findById(donation.getId()).orElseThrow();
        assertThat(reloaded.getAvailableQuantity()).isEqualTo(3);
        assertThat(reloaded.getReservedQuantity()).isZero();
        assertThat(reservationRepository.findByRequestReference("it-ref-2")).isEmpty();
    }

    @Test
    void reserve_expiredDonation_isRejected() {
        Donation expired = saveDonation(10, Instant.now().plus(Duration.ofDays(1)), Instant.now().minus(Duration.ofMinutes(5)));

        assertThatThrownBy(() -> reservationService.reserve(expired.getId(), new ReserveRequest("it-ref-3", "NGO A", 1)))
                .isInstanceOf(DonationExpiredException.class);

        assertThat(donationRepository.findById(expired.getId()).orElseThrow().getAvailableQuantity()).isEqualTo(10);
    }

    @Test
    void reserve_sameReferenceTwice_reservesOnlyOnce() {
        Donation donation = saveValidDonation(10);
        ReserveRequest request = new ReserveRequest("it-ref-4", "NGO A", 4);

        var first = reservationService.reserve(donation.getId(), request);
        var second = reservationService.reserve(donation.getId(), request);

        assertThat(second.id()).isEqualTo(first.id());
        assertThat(donationRepository.findById(donation.getId()).orElseThrow().getAvailableQuantity()).isEqualTo(6);
    }

    @Test
    void cancel_returnsStockToAvailable() {
        Donation donation = saveValidDonation(10);
        var reservation = reservationService.reserve(donation.getId(), new ReserveRequest("it-ref-5", "NGO A", 4));

        var cancelled = reservationService.cancel(reservation.id());

        assertThat(cancelled.status()).isEqualTo(ReservationStatus.CANCELLED);
        Donation reloaded = donationRepository.findById(donation.getId()).orElseThrow();
        assertThat(reloaded.getAvailableQuantity()).isEqualTo(10);
        assertThat(reloaded.getReservedQuantity()).isZero();
    }

    @Test
    void confirm_consumesReservedStock() {
        Donation donation = saveValidDonation(10);
        var reservation = reservationService.reserve(donation.getId(), new ReserveRequest("it-ref-6", "NGO A", 4));

        reservationService.confirm(reservation.id());

        Donation reloaded = donationRepository.findById(donation.getId()).orElseThrow();
        assertThat(reloaded.getAvailableQuantity()).isEqualTo(6);
        assertThat(reloaded.getReservedQuantity()).isZero();   // 4 units have left the building
    }

    /**
     * THE concurrency test. 60 threads each try to reserve 1 unit of a donation that has only 20.
     * Exactly 20 must succeed, 40 must be rejected, and the stock must end at exactly zero - never negative.
     * A "read, check in Java, save" implementation would fail this test.
     */
    @Test
    void concurrentReservations_neverOverAllocateStock() throws Exception {
        final int stock = 20;
        final int attempts = 60;
        Donation donation = saveValidDonation(stock);
        Long donationId = donation.getId();

        ExecutorService pool = Executors.newFixedThreadPool(16);
        CountDownLatch startSignal = new CountDownLatch(1);   // so all threads fire at (nearly) the same moment
        List<Future<Boolean>> results = new ArrayList<>();

        for (int i = 0; i < attempts; i++) {
            final int attemptNumber = i;
            Callable<Boolean> task = () -> {
                startSignal.await();
                try {
                    reservationService.reserve(donationId,
                            new ReserveRequest("concurrent-" + attemptNumber, "NGO " + attemptNumber, 1));
                    return true;
                } catch (InsufficientStockException expected) {
                    return false;
                }
            };
            results.add(pool.submit(task));
        }
        startSignal.countDown();

        int succeeded = 0;
        for (Future<Boolean> result : results) {
            if (result.get(60, TimeUnit.SECONDS)) {
                succeeded++;
            }
        }
        pool.shutdown();

        Donation reloaded = donationRepository.findById(donationId).orElseThrow();
        assertThat(succeeded).as("successful reservations").isEqualTo(stock);
        assertThat(reloaded.getAvailableQuantity()).as("available stock").isZero();
        assertThat(reloaded.getReservedQuantity()).as("reserved stock").isEqualTo(stock);
        long reservationsForThisDonation = reservationRepository.findAll().stream()
                .filter(r -> r.getDonationId().equals(donationId)).count();
        assertThat(reservationsForThisDonation).isEqualTo(stock);
    }
}
