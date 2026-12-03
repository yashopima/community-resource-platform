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
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/** Runs the real database constraint: the same eventId, delivered many times (even simultaneously), is stored once. */
@SpringBootTest(properties = "notification.simulation.failure-rate=0.0")
@ActiveProfiles("test")
class NotificationIdempotencyIntegrationTest {

    @Autowired
    private NotificationService service;
    @Autowired
    private NotificationEventRepository repository;

    private ReservationEventMessage event(String id) {
        return new ReservationEventMessage(id, EventType.RESERVATION_CREATED, 1L, 1L, "Rice", "Canteen",
                "canteen@example.org", "Hope Foundation", 5, "kg", Instant.now());
    }

    @Test
    void sameEventProcessedTwiceSequentially_createsOneRecord() {
        service.handleReservationEvent(event("seq-1"));
        service.handleReservationEvent(event("seq-1"));

        assertThat(repository.findAll().stream().filter(n -> n.getEventId().equals("seq-1"))).hasSize(1);
    }

    @Test
    void sameEventDeliveredConcurrently_createsOneRecord() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(8);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<?>> futures = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            futures.add(pool.submit(() -> {
                start.await();
                service.handleReservationEvent(event("race-1"));
                return null;
            }));
        }
        start.countDown();
        for (Future<?> f : futures) {
            f.get(30, TimeUnit.SECONDS);   // none of the duplicates may throw
        }
        pool.shutdown();

        List<NotificationEvent> stored = repository.findAll().stream()
                .filter(n -> n.getEventId().equals("race-1")).toList();
        assertThat(stored).hasSize(1);
        assertThat(stored.get(0).getStatus()).isEqualTo(NotificationStatus.SENT);
    }
}
