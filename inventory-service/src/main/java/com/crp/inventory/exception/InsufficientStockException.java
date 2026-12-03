package com.crp.inventory.exception;

/** Not enough available quantity to satisfy the reservation. Maps to HTTP 409. */
public class InsufficientStockException extends BusinessConflictException {
    public InsufficientStockException(String message) {
        super(message);
    }
}
