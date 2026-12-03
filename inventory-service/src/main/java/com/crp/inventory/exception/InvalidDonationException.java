package com.crp.inventory.exception;

/** Business-level validation failure that bean validation cannot express. Maps to HTTP 400. */
public class InvalidDonationException extends RuntimeException {
    public InvalidDonationException(String message) {
        super(message);
    }
}
