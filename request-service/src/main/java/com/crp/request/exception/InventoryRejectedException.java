package com.crp.request.exception;

/**
 * Inventory Service answered, and the answer was "no" (HTTP 4xx): not enough stock, donation expired,
 * donation not found, reservation in the wrong state... This is a business outcome, not a failure of the system.
 */
public class InventoryRejectedException extends RuntimeException {

    private final int inventoryStatus;

    public InventoryRejectedException(int inventoryStatus, String message) {
        super(message);
        this.inventoryStatus = inventoryStatus;
    }

    public int getInventoryStatus() {
        return inventoryStatus;
    }
}
