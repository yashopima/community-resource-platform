package com.crp.inventory.entity;

/**
 * Status of a donation as seen by API clients.
 *
 * This status is DERIVED from stored data (stock, withdrawn flag, deadlines) every time it is
 * read, instead of being stored in its own column. Why? A stored status can silently become wrong
 * (for example, a donation expires at midnight but nothing updates the column). A derived status
 * is always consistent with the data it is computed from.
 */
public enum DonationStatus {
    /** Can be reserved right now. */
    AVAILABLE,
    /** Everything has been reserved (or handed over); nothing is left to reserve. */
    FULLY_RESERVED,
    /** Expiry date or collection deadline has passed. */
    EXPIRED,
    /** The donor withdrew the listing. */
    WITHDRAWN
}
