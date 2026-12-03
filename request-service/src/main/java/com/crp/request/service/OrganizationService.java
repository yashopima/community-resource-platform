package com.crp.request.service;

import com.crp.request.dto.OrganizationResponse;
import com.crp.request.dto.PageResponse;
import com.crp.request.dto.RegisterOrganizationRequest;
import com.crp.request.entity.Organization;
import com.crp.request.exception.DuplicateResourceException;
import com.crp.request.exception.ResourceNotFoundException;
import com.crp.request.repository.OrganizationRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class OrganizationService {

    private static final Logger log = LoggerFactory.getLogger(OrganizationService.class);
    private static final int MAX_PAGE_SIZE = 100;

    private final OrganizationRepository organizationRepository;

    public OrganizationService(OrganizationRepository organizationRepository) {
        this.organizationRepository = organizationRepository;
    }

    @Transactional
    public OrganizationResponse register(RegisterOrganizationRequest request) {
        // Friendly check first; the UNIQUE constraint on email is the real guarantee under concurrency.
        if (organizationRepository.existsByEmailIgnoreCase(request.email())) {
            throw new DuplicateResourceException("An organization with email " + request.email() + " is already registered");
        }
        Organization organization = new Organization();
        organization.setName(request.name());
        organization.setType(request.type());
        organization.setContactPerson(request.contactPerson());
        organization.setEmail(request.email());
        organization.setPhone(request.phone());
        organization.setCity(request.city());
        organization.setArea(request.area());
        organization.setAddressLine(request.addressLine());

        Organization saved = organizationRepository.save(organization);
        log.info("Registered organization id={} name={}", saved.getId(), saved.getName());
        return OrganizationResponse.from(saved);
    }

    @Transactional(readOnly = true)
    public OrganizationResponse getOrganization(Long id) {
        return OrganizationResponse.from(findOrganization(id));
    }

    @Transactional(readOnly = true)
    public PageResponse<OrganizationResponse> listOrganizations(int page, int size) {
        PageRequest pageRequest = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), MAX_PAGE_SIZE),
                Sort.by(Sort.Direction.DESC, "createdAt"));
        return PageResponse.from(organizationRepository.findAll(pageRequest).map(OrganizationResponse::from));
    }

    public Organization findOrganization(Long id) {
        return organizationRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Organization " + id + " not found"));
    }
}
