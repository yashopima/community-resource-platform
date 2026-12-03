package com.crp.inventory.exception;

/**
 * Base class for "the request is valid, but the current state of the data does not allow it".
 * All subclasses map to HTTP 409 Conflict.
 */
public abstract class BusinessConflictException extends RuntimeException {
    protected BusinessConflictException(String message) {
        super(message);
    }
}
