package com.crp.inventory.messaging;

import com.crp.inventory.config.RabbitConfig;
import com.crp.inventory.dto.ReservationEvent;
import com.crp.inventory.dto.ReservationEventType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Publishes reservation events to RabbitMQ - but only AFTER the database transaction has committed.
 *
 * Why after commit? If we published inside the transaction and the transaction later rolled back,
 * Notification Service would announce a reservation that never happened.
 *
 * KNOWN LIMITATION (documented in README and architecture.md):
 * The database commit and the message publish are two separate steps, not one atomic transaction.
 * If the application crashes (or RabbitMQ is down) in the tiny window between "commit" and "publish",
 * the reservation exists but its event is never sent. We log the failure; we do not claim exactly-once.
 * The standard fix is the "transactional outbox" pattern (listed under future improvements).
 */
@Component
public class ReservationEventPublisher {

    private static final Logger log = LoggerFactory.getLogger(ReservationEventPublisher.class);

    private final RabbitTemplate rabbitTemplate;

    public ReservationEventPublisher(RabbitTemplate rabbitTemplate) {
        this.rabbitTemplate = rabbitTemplate;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void publish(ReservationEvent event) {
        String routingKey = routingKeyFor(event.eventType());
        try {
            // CorrelationData carries the eventId so the broker's confirm callback can name the event.
            rabbitTemplate.convertAndSend(RabbitConfig.EXCHANGE, routingKey, event,
                    new CorrelationData(event.eventId()));
            log.info("Published {} (eventId={}, reservationId={}) with routing key {}",
                    event.eventType(), event.eventId(), event.reservationId(), routingKey);
        } catch (AmqpException ex) {
            // The reservation is already committed; do not fail the caller's request because of messaging.
            log.error("FAILED to publish {} (eventId={}, reservationId={}). The reservation is saved but "
                            + "no notification will be sent for it.",
                    event.eventType(), event.eventId(), event.reservationId(), ex);
        }
    }

    static String routingKeyFor(ReservationEventType type) {
        return switch (type) {
            case RESERVATION_CREATED -> RabbitConfig.ROUTING_KEY_CREATED;
            case RESERVATION_CONFIRMED -> RabbitConfig.ROUTING_KEY_CONFIRMED;
            case RESERVATION_CANCELLED -> RabbitConfig.ROUTING_KEY_CANCELLED;
        };
    }
}
