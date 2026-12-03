package com.crp.request.exception;

/** The requested status change is not allowed from the current status. Maps to HTTP 409. */
public class InvalidStatusTransitionException extends RuntimeException {
    public InvalidStatusTransitionException(String message) {
        super(message);
    }
}
