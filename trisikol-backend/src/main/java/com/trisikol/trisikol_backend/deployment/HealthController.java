package com.trisikol.trisikol_backend.deployment;

import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** Generic readiness only: never return credentials, schema or exception details. */
@RestController
public class HealthController {
    private final JdbcTemplate jdbc;
    @org.springframework.beans.factory.annotation.Value("${trisikol.preview.neon:false}")
    private boolean neonPreview;
    public HealthController(JdbcTemplate jdbc) { this.jdbc = jdbc; }
    @GetMapping("/api/health") public ResponseEntity<Map<String, String>> health() {
        try {
            boolean ready = Integer.valueOf(1).equals(jdbc.queryForObject("SELECT 1", Integer.class));
            var response = ResponseEntity.status(ready ? 200 : 503);
            if (neonPreview) response.header("X-TrisiKol-Preview", "neon");
            return response.body(Map.of("status", ready ? "UP" : "DOWN"));
        } catch (org.springframework.dao.DataAccessException error) {
            return ResponseEntity.status(503).body(Map.of("status", "DOWN"));
        }
    }
}
