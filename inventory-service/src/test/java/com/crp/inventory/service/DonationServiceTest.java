package com.crp.inventory.service;

import com.crp.inventory.dto.CreateDonationRequest;
import com.crp.inventory.dto.DonationResponse;
import com.crp.inventory.entity.Donation;
import com.crp.inventory.entity.DonationCategory;
import com.crp.inventory.entity.DonationStatus;
import com.crp.inventory.exception.DonationNotAvailableException;
import com.crp.inventory.exception.InvalidDonationException;
import com.crp.inventory.repository.DonationRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DonationServiceTest {

    private static final Instant NOW = Instant.parse("2026-11-14T10:00:00Z");

    @Mock
    private DonationRepository donationRepository;

    private DonationService service;

    @BeforeEach
    void setUp() {
        service = new DonationService(donationRepository, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private CreateDonationRequest request(DonationCategory category, Instant expiry, Instant deadline) {
        return new CreateDonationRequest("Cooked rice", "Leftovers", category, "Canteen", "canteen@example.org",
                null, "kg", 20, "Bengaluru", "Koramangala", null, null, null, expiry, deadline);
    }

    @Test
    void create_setsInitialStockAndAvailableStatus() {
        when(donationRepository.save(any(Donation.class))).thenAnswer(inv -> inv.getArgument(0));

        DonationResponse response = service.createDonation(request(DonationCategory.FOOD,
                NOW.plus(Duration.ofDays(2)), NOW.plus(Duration.ofDays(1))));

        assertThat(response.totalQuantity()).isEqualTo(20);
        assertThat(response.availableQuantity()).isEqualTo(20);
        assertThat(response.reservedQuantity()).isZero();
        assertThat(response.status()).isEqualTo(DonationStatus.AVAILABLE);
    }

    @Test
    void create_foodWithoutExpiry_isRejected() {
        assertThatThrownBy(() -> service.createDonation(request(DonationCategory.FOOD, null, NOW.plus(Duration.ofDays(1)))))
                .isInstanceOf(InvalidDonationException.class)
                .hasMessageContaining("expiryDate");
        verify(donationRepository, never()).save(any(Donation.class));
    }

    @Test
    void create_nonFoodWithoutExpiry_isAccepted() {
        when(donationRepository.save(any(Donation.class))).thenAnswer(inv -> inv.getArgument(0));

        DonationResponse response = service.createDonation(request(DonationCategory.BOOKS, null, NOW.plus(Duration.ofDays(30))));

        assertThat(response.category()).isEqualTo(DonationCategory.BOOKS);
    }

    @Test
    void create_collectionDeadlineInPast_isRejected() {
        assertThatThrownBy(() -> service.createDonation(request(DonationCategory.BOOKS, null, NOW.minus(Duration.ofHours(1)))))
                .isInstanceOf(InvalidDonationException.class)
                .hasMessageContaining("collectionDeadline");
    }

    @Test
    void withdraw_withPendingReservations_isRefused() {
        Donation donation = new Donation();
        donation.setUnit("kg");
        donation.initializeStock(10);
        ReflectionTestUtils.setField(donation, "reservedQuantity", 3);
        when(donationRepository.withdraw(1L)).thenReturn(0);
        when(donationRepository.findById(1L)).thenReturn(Optional.of(donation));

        assertThatThrownBy(() -> service.withdrawDonation(1L))
                .isInstanceOf(DonationNotAvailableException.class)
                .hasMessageContaining("3 reserved");
    }
}
