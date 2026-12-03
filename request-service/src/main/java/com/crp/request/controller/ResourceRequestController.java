package com.crp.request.controller;

import com.crp.request.dto.CreateResourceRequest;
import com.crp.request.dto.PageResponse;
import com.crp.request.dto.ResourceRequestResponse;
import com.crp.request.dto.UpdateRequestStatusRequest;
import com.crp.request.entity.RequestStatus;
import com.crp.request.service.ResourceRequestService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.net.URI;

@RestController
@RequestMapping("/api/requests")
@Tag(name = "Donation requests")
public class ResourceRequestController {

    private final ResourceRequestService requestService;

    public ResourceRequestController(ResourceRequestService requestService) {
        this.requestService = requestService;
    }

    @Operation(summary = "Create a donation request",
            description = "Calls Inventory Service to reserve the stock. Always returns 201 when the request record "
                    + "was created: check 'status' - RESERVED means success, REJECTED means Inventory refused "
                    + "(see 'failureReason'). Returns 503 if Inventory Service is unreachable (request stays PENDING).")
    @PostMapping
    public ResponseEntity<ResourceRequestResponse> create(@Valid @RequestBody CreateResourceRequest request) {
        ResourceRequestResponse created = requestService.createRequest(request);
        URI location = ServletUriComponentsBuilder.fromCurrentRequest().path("/{id}")
                .buildAndExpand(created.id()).toUri();
        return ResponseEntity.created(location).body(created);
    }

    @Operation(summary = "Get a request by ID")
    @GetMapping("/{id}")
    public ResourceRequestResponse getById(@PathVariable Long id) {
        return requestService.getRequest(id);
    }

    @Operation(summary = "List requests, optionally filtered by organization, donation or status")
    @GetMapping
    public PageResponse<ResourceRequestResponse> list(@RequestParam(required = false) Long organizationId,
                                                      @RequestParam(required = false) Long donationId,
                                                      @RequestParam(required = false) RequestStatus status,
                                                      @RequestParam(defaultValue = "0") int page,
                                                      @RequestParam(defaultValue = "20") int size) {
        return requestService.listRequests(organizationId, donationId, status, page, size);
    }

    @Operation(summary = "Update request status (CONFIRMED or CANCELLED)")
    @PatchMapping("/{id}/status")
    public ResourceRequestResponse updateStatus(@PathVariable Long id,
                                                @Valid @RequestBody UpdateRequestStatusRequest request) {
        return requestService.updateStatus(id, request.status());
    }
}
