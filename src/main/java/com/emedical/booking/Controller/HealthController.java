package com.emedical.booking.Controller;

import java.time.Instant;
import java.util.Map;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import com.emedical.booking.dto.ResponseDTO.ResponseDTO;

@RestController
public class HealthController {

    @GetMapping({"/health", "/api/health"})
    public ResponseEntity<ResponseDTO<Map<String, Object>>> health() {
        Map<String, Object> status = Map.of(
                "status", "UP",
                "service", "emedical-booking-backend",
                "timestamp", Instant.now().toString());
        return ResponseEntity.ok(new ResponseDTO<>(true, "Backend server is running", status));
    }
}
