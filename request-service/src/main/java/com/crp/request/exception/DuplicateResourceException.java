package com.crp.request.exception;

/** Maps to HTTP 409 (e.g. an organization email that is already registered). */
public class DuplicateResourceException extends RuntimeException {
    public DuplicateResourceException(String message) {
        super(message);
    }
}
