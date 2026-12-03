package com.crp.request;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Request Service entry point.
 *
 * Owns recipient organizations and their donation requests (requests_db).
 * It never reads or writes donation stock itself: it asks Inventory Service over REST.
 */
@SpringBootApplication
public class RequestServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(RequestServiceApplication.class, args);
    }
}
