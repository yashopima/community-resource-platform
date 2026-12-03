package com.crp.inventory.controller;

import com.crp.inventory.dto.CreateDonationRequest;
import com.crp.inventory.dto.DonationResponse;
import com.crp.inventory.dto.PageResponse;
import com.crp.inventory.dto.UpdateDonationRequest;
import com.crp.inventory.entity.DonationCategory;
import com.crp.inventory.service.DonationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.net.URI;

/** HTTP layer only: parse input, call the service, return the response. No business logic here. */
@RestController
@RequestMapping("/api/donations")
@Tag(name = "Donations")
public class DonationController {

    private final DonationService donationService;

    public DonationController(DonationService donationService) {
        this.donationService = donationService;
    }

    @Operation(summary = "Create a donation listing")
    @PostMapping
    public ResponseEntity<DonationResponse> create(@Valid @RequestBody CreateDonationRequest request) {
        DonationResponse created = donationService.createDonation(request);
        URI location = ServletUriComponentsBuilder.fromCurrentRequest().path("/{id}")
                .buildAndExpand(created.id()).toUri();
        return ResponseEntity.created(location).body(created);
    }

    @Operation(summary = "Get a donation by ID")
    @GetMapping("/{id}")
    public DonationResponse getById(@PathVariable Long id) {
        return donationService.getDonation(id);
    }

    @Operation(summary = "List donations, optionally filtered by category, city and area",
            description = "By default only donations that can be reserved right now are returned "
                    + "(stock left, not withdrawn, not expired). Pass availableOnly=false to see everything.")
    @GetMapping
    public PageResponse<DonationResponse> list(
            @RequestParam(required = false) DonationCategory category,
            @RequestParam(required = false) String city,
            @RequestParam(required = false) String area,
            @RequestParam(defaultValue = "true") boolean availableOnly,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return donationService.listDonations(category, city, area, availableOnly, page, size);
    }

    @Operation(summary = "Update descriptive fields of a donation (stock cannot be changed here)")
    @PutMapping("/{id}")
    public DonationResponse update(@PathVariable Long id, @Valid @RequestBody UpdateDonationRequest request) {
        return donationService.updateDonation(id, request);
    }

    @Operation(summary = "Withdraw a donation (only if it has no pending reservations)")
    @PostMapping("/{id}/withdraw")
    public DonationResponse withdraw(@PathVariable Long id) {
        return donationService.withdrawDonation(id);
    }
}
