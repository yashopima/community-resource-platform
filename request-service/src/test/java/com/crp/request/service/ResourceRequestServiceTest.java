package com.crp.request.service;

import com.crp.request.client.InventoryClient;
import com.crp.request.client.InventoryReservationPayload;
import com.crp.request.client.InventoryReservationResult;
import com.crp.request.dto.CreateResourceRequest;
import com.crp.request.dto.ResourceRequestResponse;
import com.crp.request.entity.Organization;
import com.crp.request.entity.RequestStatus;
import com.crp.request.entity.ResourceRequest;
import com.crp.request.exception.InvalidStatusTransitionException;
import com.crp.request.exception.InventoryRejectedException;
import com.crp.request.exception.InventoryUnavailableException;
import com.crp.request.exception.ResourceNotFoundException;
import com.crp.request.repository.ResourceRequestRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Instant;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** Unit tests: Inventory Service is replaced by a mock, so these run instantly and need no network. */
@ExtendWith(MockitoExtension.class)
class ResourceRequestServiceTest {

    @Mock
    private ResourceRequestRepository requestRepository;
    @Mock
    private OrganizationService organizationService;
    @Mock
    private InventoryClient inventoryClient;

    private ResourceRequestService service;
    private Organization organization;

    @BeforeEach
    void setUp() {
        service = new ResourceRequestService(requestRepository, organizationService, inventoryClient);
        organization = new Organization();
        organization.setName("Hope Foundation");
        ReflectionTestUtils.setField(organization, "id", 1L);
    }

    private InventoryReservationResult inventoryResult(long reservationId) {
        return new InventoryReservationResult(reservationId, 7L, "ref", "Hope Foundation", 10, "RESERVED",
                Instant.now(), Instant.now());
    }

    private ResourceRequest existingRequest(RequestStatus status) {
        ResourceRequest r = new ResourceRequest("ref-1", organization, 7L, 10, null);
        ReflectionTestUtils.setField(r, "id", 5L);
        if (status == RequestStatus.RESERVED) {
            r.markReserved(99L);
        } else if (status == RequestStatus.CONFIRMED) {
            r.markReserved(99L);
            r.markConfirmed();
        } else if (status == RequestStatus.REJECTED) {
            r.markRejected("no stock");
        }
        return r;
    }

    // ------------------------------------------------------------ create

    @Test
    void create_whenInventoryReserves_requestBecomesReserved() {
        when(organizationService.findOrganization(1L)).thenReturn(organization);
        when(requestRepository.save(any(ResourceRequest.class))).thenAnswer(inv -> inv.getArgument(0));
        when(inventoryClient.reserve(anyLong(), any(InventoryReservationPayload.class))).thenReturn(inventoryResult(99L));

        ResourceRequestResponse response = service.createRequest(new CreateResourceRequest(1L, 7L, 10, "notes"));

        assertThat(response.status()).isEqualTo(RequestStatus.RESERVED);
        assertThat(response.reservationId()).isEqualTo(99L);

        // The idempotency key sent to Inventory must be the request's own reference.
        ArgumentCaptor<InventoryReservationPayload> payload = ArgumentCaptor.forClass(InventoryReservationPayload.class);
        verify(inventoryClient).reserve(org.mockito.ArgumentMatchers.eq(7L), payload.capture());
        assertThat(payload.getValue().requestReference()).isEqualTo(response.reference());
        assertThat(payload.getValue().recipientName()).isEqualTo("Hope Foundation");
        assertThat(payload.getValue().quantity()).isEqualTo(10);
    }

    @Test
    void create_whenInventoryRejects_requestIsRecordedAsRejectedWithReason() {
        when(organizationService.findOrganization(1L)).thenReturn(organization);
        when(requestRepository.save(any(ResourceRequest.class))).thenAnswer(inv -> inv.getArgument(0));
        when(inventoryClient.reserve(anyLong(), any(InventoryReservationPayload.class)))
                .thenThrow(new InventoryRejectedException(409, "Requested 10 kg but only 2 available"));

        ResourceRequestResponse response = service.createRequest(new CreateResourceRequest(1L, 7L, 10, null));

        assertThat(response.status()).isEqualTo(RequestStatus.REJECTED);
        assertThat(response.failureReason()).contains("only 2 available");
        assertThat(response.reservationId()).isNull();
    }

    @Test
    void create_whenInventoryUnavailable_requestStaysPendingAndExceptionPropagates() {
        when(organizationService.findOrganization(1L)).thenReturn(organization);
        when(requestRepository.save(any(ResourceRequest.class))).thenAnswer(inv -> inv.getArgument(0));
        when(inventoryClient.reserve(anyLong(), any(InventoryReservationPayload.class)))
                .thenThrow(new InventoryUnavailableException("timeout", new RuntimeException("boom")));

        assertThatThrownBy(() -> service.createRequest(new CreateResourceRequest(1L, 7L, 10, null)))
                .isInstanceOf(InventoryUnavailableException.class);

        // Saved exactly once (as PENDING). We never overwrote it with a guess.
        ArgumentCaptor<ResourceRequest> saved = ArgumentCaptor.forClass(ResourceRequest.class);
        verify(requestRepository).save(saved.capture());
        assertThat(saved.getValue().getStatus()).isEqualTo(RequestStatus.PENDING);
    }

    @Test
    void create_unknownOrganization_failsWithoutCallingInventory() {
        when(organizationService.findOrganization(42L)).thenThrow(new ResourceNotFoundException("Organization 42 not found"));

        assertThatThrownBy(() -> service.createRequest(new CreateResourceRequest(42L, 7L, 10, null)))
                .isInstanceOf(ResourceNotFoundException.class);

        verifyNoInteractions(inventoryClient);
        verify(requestRepository, never()).save(any(ResourceRequest.class));
    }

    // ------------------------------------------------------ status updates

    @Test
    void confirm_reservedRequest_callsInventoryAndBecomesConfirmed() {
        when(requestRepository.findById(5L)).thenReturn(Optional.of(existingRequest(RequestStatus.RESERVED)));
        when(requestRepository.save(any(ResourceRequest.class))).thenAnswer(inv -> inv.getArgument(0));
        when(inventoryClient.confirm(99L)).thenReturn(inventoryResult(99L));

        ResourceRequestResponse response = service.updateStatus(5L, RequestStatus.CONFIRMED);

        assertThat(response.status()).isEqualTo(RequestStatus.CONFIRMED);
        verify(inventoryClient).confirm(99L);
    }

    @Test
    void cancel_reservedRequest_releasesStockInInventory() {
        when(requestRepository.findById(5L)).thenReturn(Optional.of(existingRequest(RequestStatus.RESERVED)));
        when(requestRepository.save(any(ResourceRequest.class))).thenAnswer(inv -> inv.getArgument(0));
        when(inventoryClient.cancel(99L)).thenReturn(inventoryResult(99L));

        ResourceRequestResponse response = service.updateStatus(5L, RequestStatus.CANCELLED);

        assertThat(response.status()).isEqualTo(RequestStatus.CANCELLED);
        verify(inventoryClient).cancel(99L);
    }

    @Test
    void cancel_pendingRequest_isLocalOnly() {
        when(requestRepository.findById(5L)).thenReturn(Optional.of(existingRequest(RequestStatus.PENDING)));
        when(requestRepository.save(any(ResourceRequest.class))).thenAnswer(inv -> inv.getArgument(0));

        ResourceRequestResponse response = service.updateStatus(5L, RequestStatus.CANCELLED);

        assertThat(response.status()).isEqualTo(RequestStatus.CANCELLED);
        verifyNoInteractions(inventoryClient);
    }

    @Test
    void confirm_pendingRequest_isNotAllowed() {
        when(requestRepository.findById(5L)).thenReturn(Optional.of(existingRequest(RequestStatus.PENDING)));

        assertThatThrownBy(() -> service.updateStatus(5L, RequestStatus.CONFIRMED))
                .isInstanceOf(InvalidStatusTransitionException.class);
        verifyNoInteractions(inventoryClient);
    }

    @Test
    void cancel_confirmedRequest_isNotAllowed() {
        when(requestRepository.findById(5L)).thenReturn(Optional.of(existingRequest(RequestStatus.CONFIRMED)));

        assertThatThrownBy(() -> service.updateStatus(5L, RequestStatus.CANCELLED))
                .isInstanceOf(InvalidStatusTransitionException.class);
    }

    @Test
    void setSystemStatusManually_isNotAllowed() {
        when(requestRepository.findById(5L)).thenReturn(Optional.of(existingRequest(RequestStatus.RESERVED)));

        assertThatThrownBy(() -> service.updateStatus(5L, RequestStatus.REJECTED))
                .isInstanceOf(InvalidStatusTransitionException.class);
    }

    @Test
    void repeatingSameStatus_isIdempotent() {
        when(requestRepository.findById(5L)).thenReturn(Optional.of(existingRequest(RequestStatus.CONFIRMED)));

        ResourceRequestResponse response = service.updateStatus(5L, RequestStatus.CONFIRMED);

        assertThat(response.status()).isEqualTo(RequestStatus.CONFIRMED);
        verifyNoInteractions(inventoryClient);
        verify(requestRepository, never()).save(any(ResourceRequest.class));
    }

    @Test
    void confirm_whenInventoryUnavailable_statusIsNotChanged() {
        ResourceRequest reserved = existingRequest(RequestStatus.RESERVED);
        when(requestRepository.findById(5L)).thenReturn(Optional.of(reserved));
        when(inventoryClient.confirm(99L)).thenThrow(new InventoryUnavailableException("down", new RuntimeException()));

        assertThatThrownBy(() -> service.updateStatus(5L, RequestStatus.CONFIRMED))
                .isInstanceOf(InventoryUnavailableException.class);

        assertThat(reserved.getStatus()).isEqualTo(RequestStatus.RESERVED);
        verify(requestRepository, never()).save(any(ResourceRequest.class));
    }
}
