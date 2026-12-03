package com.crp.notification.exception;

/** Thrown by the (simulated) sender when delivery fails. Handled inside NotificationService, never reaches HTTP. */
public class NotificationDeliveryException extends RuntimeException {
    public NotificationDeliveryException(String message) {
        super(message);
    }
}
