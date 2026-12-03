package com.crp.inventory.exception;

/** The reservation is in a state that does not allow the requested transition. Maps to HTTP 409. */
public class InvalidReservationStateException extends BusinessConflictException {
    public InvalidReservationStateException(String message) {
        super(message);
    }
}
