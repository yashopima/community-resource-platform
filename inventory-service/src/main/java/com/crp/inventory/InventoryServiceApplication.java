package com.crp.inventory;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Inventory Service entry point.
 *
 * This service is the ONLY owner of donation stock. Other services (e.g. Request Service)
 * must call its REST API; they never touch the inventory_db database directly.
 */
@SpringBootApplication
public class InventoryServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(InventoryServiceApplication.class, args);
    }
}
