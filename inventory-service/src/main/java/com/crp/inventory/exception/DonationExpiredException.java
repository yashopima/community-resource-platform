package com.crp.inventory.exception;

/** The donation's expiry date or collection deadline has passed. Maps to HTTP 409. */
public class DonationExpiredException extends BusinessConflictException {
    public DonationExpiredException(String message) {
        super(message);
    }
}
