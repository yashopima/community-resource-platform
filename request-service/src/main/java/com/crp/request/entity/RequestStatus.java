package com.crp.request.entity;

/**
 * Lifecycle of a donation request.
 *
 *   PENDING   - saved locally, Inventory Service has not answered yet (or was unreachable)
 *   RESERVED  - Inventory Service reserved the stock
 *   REJECTED  - Inventory Service refused (insufficient stock, expired, not found, ...)
 *   CONFIRMED - goods collected (reservation confirmed in Inventory Service)
 *   CANCELLED - request cancelled (reservation released in Inventory Service if there was one)
 *
 * Clients may set only CONFIRMED and CANCELLED; the other statuses are set by the system.
 */
public enum RequestStatus {
    PENDING, RESERVED, REJECTED, CONFIRMED, CANCELLED
}
