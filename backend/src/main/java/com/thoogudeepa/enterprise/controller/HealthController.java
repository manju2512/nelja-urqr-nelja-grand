package com.thoogudeepa.enterprise.controller;

import com.thoogudeepa.enterprise.repository.DiningTableRepository;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.lang.management.ManagementFactory;
import java.time.Instant;
import java.util.Map;

@RestController
public class HealthController {

    private final DiningTableRepository tableRepo;

    public HealthController(DiningTableRepository tableRepo) {
        this.tableRepo = tableRepo;
    }

    @GetMapping({"/api/v1/health", "/api/health"})
    public Map<String, Object> health() {
        long start = System.currentTimeMillis();
        long tableCount = tableRepo.count();
        long latencyMs = System.currentTimeMillis() - start;
        return Map.of(
                "status", "UP",
                "service", "nelja-urqr-backend",
                "timestamp", Instant.now().toString(),
                "uptimeSeconds", ManagementFactory.getRuntimeMXBean().getUptime() / 1000,
                "database", Map.of("status", "CONNECTED", "latencyMs", latencyMs, "tables", tableCount)
        );
    }
}
