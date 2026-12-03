package com.crp.notification;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Notification Service entry point.
 *
 * Consumes reservation events from RabbitMQ, records them in notifications_db and tracks (simulated)
 * delivery status. It never calls the other services and has no access to their databases.
 */
@SpringBootApplication
public class NotificationServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(NotificationServiceApplication.class, args);
    }
}
