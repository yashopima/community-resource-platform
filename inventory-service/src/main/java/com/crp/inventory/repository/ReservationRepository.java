package com.crp.inventory.repository;

import com.crp.inventory.entity.Reservation;
import com.crp.inventory.entity.ReservationStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Optional;

public interface ReservationRepository extends JpaRepository<Reservation, Long> {

    Optional<Reservation> findByRequestReference(String requestReference);

    /**
     * Guarded state change: only moves the reservation if it is currently in {@code expectedStatus}.
     * If two callers race to confirm/cancel the same reservation, exactly one gets 1 and the other gets 0.
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            update Reservation r
               set r.status = :newStatus,
                   r.updatedAt = :now
             where r.id = :id
               and r.status = :expectedStatus
            """)
    int transition(@Param("id") Long id,
                   @Param("expectedStatus") ReservationStatus expectedStatus,
                   @Param("newStatus") ReservationStatus newStatus,
                   @Param("now") Instant now);
}
