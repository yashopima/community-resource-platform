package com.crp.notification.entity;

/** PENDING = recorded, delivery not finished; SENT = (simulated) delivery succeeded; FAILED = delivery failed. */
public enum NotificationStatus {
    PENDING, SENT, FAILED
}
