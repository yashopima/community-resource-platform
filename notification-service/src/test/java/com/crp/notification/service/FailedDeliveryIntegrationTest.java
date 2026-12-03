package com.crp.notification.service;

import com.crp.notification.dto.ReservationEventMessage;
import com.crp.notification.entity.EventType;
import com.crp.notification.entity.NotificationEvent;
import com.crp.notification.entity.NotificationStatus;
import com.crp.notification.repository.NotificationEventRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

/** With failure-rate=1.0 every simulated delivery fails; the event must still be recorded, as FAILED. */
@SpringBootTest(properties = "notification.simulation.failure-rate=1.0")
@ActiveProfiles("test")
class FailedDeliveryIntegrationTest {

    @Autowired
    private NotificationService service;
    @Autowired
    private NotificationEventRepository repository;

    @Test
    void failedDelivery_isRecordedAsFailed() {
        service.handleReservationEvent(new ReservationEventMessage("fail-1", EventType.RESERVATION_CONFIRMED, 1L, 1L,
                "Rice", "Canteen", "canteen@example.org", "Hope", 5, "kg", Instant.now()));

        NotificationEvent stored = repository.findAll().stream()
                .filter(n -> n.getEventId().equals("fail-1")).findFirst().orElseThrow();
        assertThat(stored.getStatus()).isEqualTo(NotificationStatus.FAILED);
        assertThat(stored.getAttempts()).isEqualTo(1);
        assertThat(stored.getLastError()).contains("Simulated");
    }
}
