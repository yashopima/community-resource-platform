package com.crp.notification.service;

import com.crp.notification.dto.ReservationEventMessage;
import com.crp.notification.entity.EventType;
import com.crp.notification.entity.NotificationEvent;
import com.crp.notification.entity.NotificationStatus;
import com.crp.notification.exception.InvalidNotificationStateException;
import com.crp.notification.messaging.SimulatedNotificationSender;
import com.crp.notification.repository.NotificationEventRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class NotificationServiceTest {

    private static final Instant NOW = Instant.parse("2026-11-14T10:00:00Z");

    @Mock
    private NotificationEventRepository repository;
    @Mock
    private SimulatedNotificationSender sender;

    private NotificationService service;

    @BeforeEach
    void setUp() {
        service = new NotificationService(repository, sender, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private ReservationEventMessage event(String eventId) {
        return new ReservationEventMessage(eventId, EventType.RESERVATION_CREATED, 10L, 1L, "Cooked rice",
                "Canteen", "canteen@example.org", "Hope Foundation", 5, "kg", NOW);
    }

    @Test
    void newEvent_isRecordedAndMarkedSent() {
        when(repository.existsByEventId("e-1")).thenReturn(false);
        when(repository.saveAndFlush(any(NotificationEvent.class))).thenAnswer(inv -> inv.getArgument(0));
        when(repository.save(any(NotificationEvent.class))).thenAnswer(inv -> inv.getArgument(0));

        service.handleReservationEvent(event("e-1"));

        ArgumentCaptor<NotificationEvent> captor = ArgumentCaptor.forClass(NotificationEvent.class);
        verify(repository).save(captor.capture());
        assertThat(captor.getValue().getStatus()).isEqualTo(NotificationStatus.SENT);
        assertThat(captor.getValue().getAttempts()).isEqualTo(1);
        assertThat(captor.getValue().getMessage()).contains("Hope Foundation").contains("5 kg");
        verify(sender).send(any(NotificationEvent.class));
    }

    @Test
    void duplicateEvent_detectedByExistsCheck_isIgnored() {
        when(repository.existsByEventId("e-1")).thenReturn(true);

        service.handleReservationEvent(event("e-1"));

        verify(repository, never()).saveAndFlush(any(NotificationEvent.class));
        verifyNoInteractions(sender);
    }

    @Test
    void duplicateEvent_detectedByUniqueConstraintRace_isIgnored() {
        when(repository.existsByEventId("e-1")).thenReturn(false);   // both consumers passed the first check...
        when(repository.saveAndFlush(any(NotificationEvent.class)))
                .thenThrow(new DataIntegrityViolationException("duplicate key"));   // ...but the DB stopped the second

        service.handleReservationEvent(event("e-1"));

        verifyNoInteractions(sender);
        verify(repository, never()).save(any(NotificationEvent.class));
    }

    @Test
    void deliveryFailure_isStoredAsFailedNotThrown() {
        when(repository.existsByEventId("e-1")).thenReturn(false);
        when(repository.saveAndFlush(any(NotificationEvent.class))).thenAnswer(inv -> inv.getArgument(0));
        when(repository.save(any(NotificationEvent.class))).thenAnswer(inv -> inv.getArgument(0));
        doThrow(new RuntimeException("smtp down")).when(sender).send(any(NotificationEvent.class));

        service.handleReservationEvent(event("e-1"));   // must not throw: the event itself was handled

        ArgumentCaptor<NotificationEvent> captor = ArgumentCaptor.forClass(NotificationEvent.class);
        verify(repository).save(captor.capture());
        assertThat(captor.getValue().getStatus()).isEqualTo(NotificationStatus.FAILED);
        assertThat(captor.getValue().getLastError()).contains("smtp down");
    }

    @Test
    void retry_onlyAllowedForFailedNotifications() {
        NotificationEvent sent = new NotificationEvent("e-1", EventType.RESERVATION_CREATED, 1L, 1L, "t",
                "a@b.c", "n", "m", NOW, NOW);
        sent.markSent(NOW);
        when(repository.findById(1L)).thenReturn(Optional.of(sent));

        assertThatThrownBy(() -> service.retry(1L)).isInstanceOf(InvalidNotificationStateException.class);
    }

    @Test
    void retry_failedNotification_canBecomeSent() {
        NotificationEvent failed = new NotificationEvent("e-1", EventType.RESERVATION_CREATED, 1L, 1L, "t",
                "a@b.c", "n", "m", NOW, NOW);
        failed.markFailed("boom", NOW);
        when(repository.findById(1L)).thenReturn(Optional.of(failed));
        when(repository.save(any(NotificationEvent.class))).thenAnswer(inv -> inv.getArgument(0));

        var response = service.retry(1L);

        assertThat(response.status()).isEqualTo(NotificationStatus.SENT);
        assertThat(response.attempts()).isEqualTo(2);
    }

    @Test
    void messageText_differsPerEventType() {
        ReservationEventMessage cancelled = new ReservationEventMessage("e", EventType.RESERVATION_CANCELLED, 1L, 1L,
                "Rice", "Canteen", "c@x.org", "Hope", 2, "kg", NOW);
        assertThat(NotificationService.buildMessage(cancelled)).contains("cancelled");
    }
}
