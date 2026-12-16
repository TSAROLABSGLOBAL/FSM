package com.wfm.inventorystub;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * WFMInventoryStub — a lightweight stand-in for the Oracle UIM 8.0 Resource Inventory
 * Management REST API (v4). It exposes the subset of UIM endpoints that WFM Backend calls
 * for the FSM/WFM device integration: search, reserve, confirm/consume, asset tracking and
 * release. Backed by an in-memory H2 database by default; switch to PostgreSQL (or any other
 * JDBC database) via the "postgres" Spring profile.
 */
@SpringBootApplication
public class WfmInventoryStubApplication {

    public static void main(String[] args) {
        SpringApplication.run(WfmInventoryStubApplication.class, args);
    }
}
