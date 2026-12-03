package com.crp.inventory.exception;

/** The donation cannot be used for this operation (e.g. withdrawn). Maps to HTTP 409. */
public class DonationNotAvailableException extends BusinessConflictException {
    public DonationNotAvailableException(String message) {
        super(message);
    }
}
