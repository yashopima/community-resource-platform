package com.crp.request.repository;

import com.crp.request.entity.ResourceRequest;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface ResourceRequestRepository
        extends JpaRepository<ResourceRequest, Long>, JpaSpecificationExecutor<ResourceRequest> {
}
