package com.crp.request.service;

import com.crp.request.client.InventoryClient;
import com.crp.request.client.InventoryReservationPayload;
import com.crp.request.client.InventoryReservationResult;
import com.crp.request.dto.CreateResourceRequest;
import com.crp.request.dto.PageResponse;
import com.crp.request.dto.ResourceRequestResponse;
import com.crp.request.entity.Organization;
import com.crp.request.entity.RequestStatus;
import com.crp.request.entity.ResourceRequest;
import com.crp.request.exception.InvalidStatusTransitionException;
import com.crp.request.exception.InventoryRejectedException;
import com.crp.request.exception.InventoryUnavailableException;
import com.crp.request.exception.ResourceNotFoundException;
import com.crp.request.repository.ResourceRequestRepository;
import com.crp.request.repository.ResourceRequestSpecifications;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;

import java.util.UUID;

/**
 * Business logic for donation requests.
 *
 * NOTE: the methods that call Inventory Service are deliberately NOT @Transactional.
 * Holding a database transaction (and a pooled connection) open while waiting for a remote HTTP call
 * is a common microservice mistake: a slow remote service would exhaust our connection pool.
 * Instead, each repository call below commits on its own (short transactions).
 *
 * The price of that choice is that a request can be left PENDING if Inventory Service becomes unreachable
 * mid-call. That is explained in the README ("Known limitations").
 */
@Service
public class ResourceRequestService {

    private static final Logger log = LoggerFactory.getLogger(ResourceRequestService.class);
    private static final int MAX_PAGE_SIZE = 100;

    private final ResourceRequestRepository requestRepository;
    private final OrganizationService organizationService;
    private final InventoryClient inventoryClient;

    public ResourceRequestService(ResourceRequestRepository requestRepository,
                                  OrganizationService organizationService,
                                  InventoryClient inventoryClient) {
        this.requestRepository = requestRepository;
        this.organizationService = organizationService;
        this.inventoryClient = inventoryClient;
    }

    /**
     * Creates a request and asks Inventory Service to reserve the stock.
     *
     * Outcomes:
     *  - Inventory reserves        -> request saved as RESERVED
     *  - Inventory says no (4xx)   -> request saved as REJECTED with the reason (still returned to the caller)
     *  - Inventory unreachable/5xx -> request stays PENDING and an InventoryUnavailableException (HTTP 503) is thrown
     */
    public ResourceRequestResponse createRequest(CreateResourceRequest dto) {
        Organization organization = organizationService.findOrganization(dto.organizationId());

        // Step 1: save first, so the request is recorded even if everything after this fails.
        // The reference is a UUID that Inventory Service uses as an idempotency key.
        ResourceRequest request = new ResourceRequest(UUID.randomUUID().toString(), organization,
                dto.donationId(), dto.quantity(), dto.notes());
        request = requestRepository.save(request);

        // Step 2: ask Inventory Service (synchronous REST call).
        try {
            InventoryReservationResult reservation = inventoryClient.reserve(dto.donationId(),
                    new InventoryReservationPayload(request.getReference(), organization.getName(), dto.quantity()));
            request.markReserved(reservation.id());
            log.info("Request {} reserved (reservationId={})", request.getId(), reservation.id());
        } catch (InventoryRejectedException ex) {
            request.markRejected(ex.getMessage());
            log.info("Request {} rejected by Inventory Service: {}", request.getId(), ex.getMessage());
        } catch (InventoryUnavailableException ex) {
            log.warn("Request {} left PENDING because Inventory Service is unavailable", request.getId());
            throw ex;
        }

        // Step 3: store the outcome.
        return ResourceRequestResponse.from(requestRepository.save(request));
    }

    public ResourceRequestResponse getRequest(Long id) {
        return ResourceRequestResponse.from(findRequest(id));
    }

    public PageResponse<ResourceRequestResponse> listRequests(Long organizationId, Long donationId,
                                                              RequestStatus status, int page, int size) {
        Specification<ResourceRequest> spec = (root, query, cb) -> cb.conjunction();
        if (organizationId != null) {
            spec = spec.and(ResourceRequestSpecifications.forOrganization(organizationId));
        }
        if (donationId != null) {
            spec = spec.and(ResourceRequestSpecifications.forDonation(donationId));
        }
        if (status != null) {
            spec = spec.and(ResourceRequestSpecifications.withStatus(status));
        }
        PageRequest pageRequest = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), MAX_PAGE_SIZE),
                Sort.by(Sort.Direction.DESC, "createdAt"));
        return PageResponse.from(requestRepository.findAll(spec, pageRequest).map(ResourceRequestResponse::from));
    }

    /**
     * Allowed changes:
     *   RESERVED  -> CONFIRMED  (tells Inventory Service to confirm the reservation)
     *   RESERVED  -> CANCELLED  (tells Inventory Service to release the stock)
     *   PENDING   -> CANCELLED  (local only: there is no reservation to release)
     * Repeating the same change is accepted and does nothing (idempotent).
     * If Inventory Service cannot be reached, the status is NOT changed and the caller can simply retry.
     */
    public ResourceRequestResponse updateStatus(Long id, RequestStatus target) {
        ResourceRequest request = findRequest(id);
        RequestStatus current = request.getStatus();

        if (current == target) {
            return ResourceRequestResponse.from(request);
        }

        switch (target) {
            case CONFIRMED -> {
                if (current != RequestStatus.RESERVED) {
                    throw notAllowed(current, target);
                }
                inventoryClient.confirm(request.getReservationId());
                request.markConfirmed();
            }
            case CANCELLED -> {
                if (current == RequestStatus.RESERVED) {
                    inventoryClient.cancel(request.getReservationId());
                } else if (current != RequestStatus.PENDING) {
                    throw notAllowed(current, target);
                }
                request.markCancelled();
            }
            default -> throw new InvalidStatusTransitionException(
                    "Status " + target + " cannot be set manually; it is set automatically by the system");
        }

        log.info("Request {} status {} -> {}", id, current, target);
        return ResourceRequestResponse.from(requestRepository.save(request));
    }

    private ResourceRequest findRequest(Long id) {
        return requestRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Request " + id + " not found"));
    }

    private InvalidStatusTransitionException notAllowed(RequestStatus from, RequestStatus to) {
        return new InvalidStatusTransitionException("Cannot change request status from " + from + " to " + to);
    }
}
