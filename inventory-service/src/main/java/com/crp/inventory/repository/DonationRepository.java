package com.crp.inventory.repository;

import com.crp.inventory.entity.Donation;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;

/**
 * Data access for donations.
 *
 * The four @Modifying queries below are the ONLY code that changes stock. Each one is a single
 * SQL UPDATE whose WHERE clause contains the business rule. The database evaluates the rule and
 * applies the change atomically while holding a row lock, so two concurrent requests can never
 * both succeed when only one unit is left.
 *
 * Each returns the number of rows changed: 1 = rule satisfied and change applied,
 * 0 = rule NOT satisfied and nothing changed.
 *
 * flushAutomatically/clearAutomatically: write pending changes first, and clear the persistence
 * context afterwards so no stale copy of the donation is read later in the same transaction.
 */
public interface DonationRepository extends JpaRepository<Donation, Long>, JpaSpecificationExecutor<Donation> {

    /**
     * Moves {@code quantity} from "available" to "reserved" - but only if enough stock is available,
     * the listing is not withdrawn, and neither the collection deadline nor the expiry date has passed.
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            update Donation d
               set d.availableQuantity = d.availableQuantity - :quantity,
                   d.reservedQuantity  = d.reservedQuantity  + :quantity
             where d.id = :id
               and d.availableQuantity >= :quantity
               and d.withdrawn = false
               and d.collectionDeadline > :now
               and (d.expiryDate is null or d.expiryDate > :now)
            """)
    int reserveStock(@Param("id") Long id, @Param("quantity") int quantity, @Param("now") Instant now);

    /** Reservation confirmed: the reserved units are consumed (they leave the "reserved" bucket for good). */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            update Donation d
               set d.reservedQuantity = d.reservedQuantity - :quantity
             where d.id = :id
               and d.reservedQuantity >= :quantity
            """)
    int confirmReservedStock(@Param("id") Long id, @Param("quantity") int quantity);

    /** Reservation cancelled: the reserved units go back to "available". */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            update Donation d
               set d.reservedQuantity  = d.reservedQuantity  - :quantity,
                   d.availableQuantity = d.availableQuantity + :quantity
             where d.id = :id
               and d.reservedQuantity >= :quantity
            """)
    int releaseReservedStock(@Param("id") Long id, @Param("quantity") int quantity);

    /** Donor withdraws the listing. Refused (0 rows) while any reservation is still pending. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            update Donation d
               set d.withdrawn = true
             where d.id = :id
               and d.reservedQuantity = 0
            """)
    int withdraw(@Param("id") Long id);
}
