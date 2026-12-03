package com.crp.notification.controller;

import com.crp.notification.dto.NotificationResponse;
import com.crp.notification.dto.PageResponse;
import com.crp.notification.entity.EventType;
import com.crp.notification.entity.NotificationStatus;
import com.crp.notification.service.NotificationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/notifications")
@Tag(name = "Notifications")
public class NotificationController {

    private final NotificationService notificationService;

    public NotificationController(NotificationService notificationService) {
        this.notificationService = notificationService;
    }

    @Operation(summary = "List notification events, optionally filtered by status, event type or donation")
    @GetMapping
    public PageResponse<NotificationResponse> list(@RequestParam(required = false) NotificationStatus status,
                                                   @RequestParam(required = false) EventType eventType,
                                                   @RequestParam(required = false) Long donationId,
                                                   @RequestParam(defaultValue = "0") int page,
                                                   @RequestParam(defaultValue = "20") int size) {
        return notificationService.listNotifications(status, eventType, donationId, page, size);
    }

    @Operation(summary = "Get a notification event by ID")
    @GetMapping("/{id}")
    public NotificationResponse getById(@PathVariable Long id) {
        return notificationService.getNotification(id);
    }

    @Operation(summary = "Retry delivery of a FAILED notification")
    @PostMapping("/{id}/retry")
    public NotificationResponse retry(@PathVariable Long id) {
        return notificationService.retry(id);
    }
}
