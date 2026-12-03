package com.crp.notification.messaging;

import com.crp.notification.config.RabbitConfig;
import com.crp.notification.dto.ReservationEventMessage;
import com.crp.notification.service.NotificationService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

/**
 * Consumes reservation events.
 *
 * Acknowledgement behaviour (acknowledge-mode: auto, see application.yml):
 *  - method returns normally            -> message is ACKed and removed from the queue
 *  - method throws                      -> Spring retries (3 attempts, growing delay); if it still fails the
 *                                          message is rejected WITHOUT requeue and RabbitMQ moves it to the
 *                                          dead-letter queue, where it can be inspected (no infinite retry loop)
 *  - unparseable JSON / bad enum value  -> rejected immediately to the dead-letter queue (retrying cannot help)
 */
@Component
public class ReservationEventListener {

    private static final Logger log = LoggerFactory.getLogger(ReservationEventListener.class);

    private final NotificationService notificationService;

    public ReservationEventListener(NotificationService notificationService) {
        this.notificationService = notificationService;
    }

    @RabbitListener(queues = RabbitConfig.QUEUE)
    public void onReservationEvent(ReservationEventMessage event) {
        if (event == null || event.eventId() == null || event.eventId().isBlank() || event.eventType() == null) {
            // A message without an event ID can never be processed idempotently: send it to the dead-letter queue.
            throw new AmqpRejectAndDontRequeueException("Invalid reservation event (missing eventId or eventType)");
        }
        log.info("Received {} (eventId={}, reservationId={})", event.eventType(), event.eventId(), event.reservationId());
        notificationService.handleReservationEvent(event);
    }
}
