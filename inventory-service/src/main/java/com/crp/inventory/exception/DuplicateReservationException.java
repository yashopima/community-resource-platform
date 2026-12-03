package com.crp.inventory.exception;

/** The same requestReference was already used for a different reservation. Maps to HTTP 409. */
public class DuplicateReservationException extends BusinessConflictException {
    public DuplicateReservationException(String message) {
        super(message);
    }
}
