package com.crp.notification.repository;

import com.crp.notification.entity.NotificationEvent;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface NotificationEventRepository
        extends JpaRepository<NotificationEvent, Long>, JpaSpecificationExecutor<NotificationEvent> {

    boolean existsByEventId(String eventId);
}
