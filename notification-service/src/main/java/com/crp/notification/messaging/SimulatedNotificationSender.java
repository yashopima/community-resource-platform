package com.crp.notification.messaging;

import com.crp.notification.entity.NotificationEvent;
import com.crp.notification.exception.NotificationDeliveryException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.concurrent.ThreadLocalRandom;

/**
 * Pretends to send an email/SMS by writing a log line. No real provider is used.
 *
 * To practise failure handling, set notification.simulation.failure-rate (0.0 - 1.0) or the environment
 * variable NOTIFICATION_FAILURE_RATE: that fraction of deliveries will fail and be stored as FAILED.
 */
@Component
public class SimulatedNotificationSender {

    private static final Logger log = LoggerFactory.getLogger(SimulatedNotificationSender.class);

    private final double failureRate;

    public SimulatedNotificationSender(@Value("${notification.simulation.failure-rate:0.0}") double failureRate) {
        this.failureRate = failureRate;
    }

    public void send(NotificationEvent notification) {
        if (ThreadLocalRandom.current().nextDouble() < failureRate) {
            throw new NotificationDeliveryException("Simulated delivery failure");
        }
        log.info("[SIMULATED EMAIL] to={} | {}", notification.getRecipientEmail(), notification.getMessage());
    }
}
