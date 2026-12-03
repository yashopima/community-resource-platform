package com.crp.inventory.entity;

/** Lifecycle of a reservation: RESERVED -> CONFIRMED or RESERVED -> CANCELLED. */
public enum ReservationStatus {
    /** Stock is held for the requester but not yet handed over. */
    RESERVED,
    /** Collection confirmed: the held stock is permanently consumed. */
    CONFIRMED,
    /** Reservation released: the held stock goes back to "available". */
    CANCELLED
}
