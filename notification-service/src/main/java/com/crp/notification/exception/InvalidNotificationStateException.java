package com.crp.notification.exception;

/** E.g. retrying a notification that is not FAILED. Maps to HTTP 409. */
public class InvalidNotificationStateException extends RuntimeException {
    public InvalidNotificationStateException(String message) {
        super(message);
    }
}
