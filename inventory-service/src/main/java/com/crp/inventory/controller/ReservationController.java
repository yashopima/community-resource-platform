package com.crp.inventory.controller;

import com.crp.inventory.dto.ReservationResponse;
import com.crp.inventory.dto.ReserveRequest;
import com.crp.inventory.service.ReservationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.net.URI;

@RestController
@Tag(name = "Reservations")
public class ReservationController {

    private final ReservationService reservationService;

    public ReservationController(ReservationService reservationService) {
        this.reservationService = reservationService;
    }

    @Operation(summary = "Reserve a quantity of a donation",
            description = "Atomic and concurrency-safe. Returns 409 if stock is insufficient, the donation expired "
                    + "or was withdrawn. Re-sending the same requestReference returns the original reservation.")
    @PostMapping("/api/donations/{donationId}/reservations")
    public ResponseEntity<ReservationResponse> reserve(@PathVariable Long donationId,
                                                       @Valid @RequestBody ReserveRequest request) {
        ReservationResponse reservation = reservationService.reserve(donationId, request);
        URI location = ServletUriComponentsBuilder.fromCurrentContextPath()
                .path("/api/reservations/{id}").buildAndExpand(reservation.id()).toUri();
        return ResponseEntity.created(location).body(reservation);
    }

    @Operation(summary = "Get a reservation by ID")
    @GetMapping("/api/reservations/{id}")
    public ReservationResponse getById(@PathVariable Long id) {
        return reservationService.getReservation(id);
    }

    @Operation(summary = "Confirm a reservation (goods collected)")
    @PostMapping("/api/reservations/{id}/confirm")
    public ReservationResponse confirm(@PathVariable Long id) {
        return reservationService.confirm(id);
    }

    @Operation(summary = "Cancel a reservation and release its stock")
    @PostMapping("/api/reservations/{id}/cancel")
    public ReservationResponse cancel(@PathVariable Long id) {
        return reservationService.cancel(id);
    }
}
