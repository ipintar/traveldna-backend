package com.traveldna.backend.controller;

import com.traveldna.backend.model.CreateActivityRequest;
import com.traveldna.backend.model.ActivityPage;
import com.traveldna.backend.model.ActivityResponse;
import com.traveldna.backend.service.ActivityService;

import java.time.LocalDate;
import java.util.UUID;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/trips/{tripId}/activities")
public class ActivityController {
    private final ActivityService service;

    ActivityController(ActivityService service) { this.service = service; }

    @PostMapping
    ResponseEntity<ActivityResponse> create(@PathVariable UUID tripId, @Valid @RequestBody CreateActivityRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.create(tripId, request));
    }

    @GetMapping
    ActivityPage findDay(@PathVariable UUID tripId, @RequestParam LocalDate date,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "50") int size) {
        return service.findDay(tripId, date, page, size);
    }
}
