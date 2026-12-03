package com.crp.request.exception;

/**
 * Inventory Service could not be reached, timed out, or returned a 5xx error. We do NOT know whether the
 * operation happened. Maps to HTTP 503 so the caller can retry later.
 */
public class InventoryUnavailableException extends RuntimeException {
    public InventoryUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
