package com.crp.request.service;

import com.crp.request.dto.OrganizationResponse;
import com.crp.request.dto.RegisterOrganizationRequest;
import com.crp.request.entity.Organization;
import com.crp.request.entity.OrganizationType;
import com.crp.request.exception.DuplicateResourceException;
import com.crp.request.repository.OrganizationRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.InjectMocks;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OrganizationServiceTest {

    @Mock
    private OrganizationRepository organizationRepository;
    @InjectMocks
    private OrganizationService service;

    private RegisterOrganizationRequest request() {
        return new RegisterOrganizationRequest("Hope Foundation", OrganizationType.NGO, "Asha Rao",
                "contact@hope.example", null, "Bengaluru", "Koramangala", null);
    }

    @Test
    void register_savesNewOrganization() {
        when(organizationRepository.existsByEmailIgnoreCase("contact@hope.example")).thenReturn(false);
        when(organizationRepository.save(any(Organization.class))).thenAnswer(inv -> inv.getArgument(0));

        OrganizationResponse response = service.register(request());

        assertThat(response.name()).isEqualTo("Hope Foundation");
        assertThat(response.type()).isEqualTo(OrganizationType.NGO);
    }

    @Test
    void register_duplicateEmail_isRejected() {
        when(organizationRepository.existsByEmailIgnoreCase("contact@hope.example")).thenReturn(true);

        assertThatThrownBy(() -> service.register(request())).isInstanceOf(DuplicateResourceException.class);
        verify(organizationRepository, never()).save(any(Organization.class));
    }
}
