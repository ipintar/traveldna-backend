package com.traveldna.backend.controller;

import com.traveldna.backend.model.CreateActivityRequest;
import com.traveldna.backend.model.ActivityPage;
import com.traveldna.backend.model.ActivityMapPage;
import com.traveldna.backend.model.ActivityResponse;
import com.traveldna.backend.model.ActivityOverlapRequest;
import com.traveldna.backend.model.ActivityOverlaps;
import com.traveldna.backend.service.ActivityService;
import com.traveldna.backend.service.ActivityConnectionService;
import com.traveldna.backend.model.ActivityConnectionRequest;
import com.traveldna.backend.model.ActivityPredecessor;
import com.traveldna.backend.model.ActivityPredecessorRequest;

import lombok.RequiredArgsConstructor;

import java.time.LocalDate;
import java.util.UUID;

import jakarta.validation.Valid;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RequiredArgsConstructor
@RestController
@RequestMapping("/api/trips/{tripId}/activities")
public class ActivityController {
    private final ActivityService service;
    private final ActivityConnectionService connections;

    @PostMapping("/previous-location")
    ActivityPredecessor previousLocation(@PathVariable UUID tripId, @Valid @RequestBody ActivityPredecessorRequest request) {
        return service.findPrevious(tripId, request);
    }

    @PutMapping("/{activityId}/connection")
    ResponseEntity<Void> updateConnection(@PathVariable UUID tripId, @PathVariable UUID activityId,
            @Valid @RequestBody ActivityConnectionRequest request) {
        connections.update(tripId, activityId, request);
        return ResponseEntity.noContent().build();
    }

    @PostMapping
    ResponseEntity<ActivityResponse> create(@PathVariable UUID tripId, @Valid @RequestBody CreateActivityRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.create(tripId, request));
    }

    @PutMapping("/{activityId}")
    ActivityResponse update(@PathVariable UUID tripId, @PathVariable UUID activityId,
            @Valid @RequestBody CreateActivityRequest request) {
        return service.update(tripId, activityId, request);
    }

    @PostMapping("/overlaps")
    ActivityOverlaps overlaps(@PathVariable UUID tripId, @Valid @RequestBody ActivityOverlapRequest request) {
        return service.findOverlaps(tripId, request);
    }

    @DeleteMapping("/{activityId}")
    ResponseEntity<Void> delete(@PathVariable UUID tripId, @PathVariable UUID activityId) {
        service.delete(tripId, activityId);
        return ResponseEntity.noContent().build();
    }

    @GetMapping
    ActivityPage findDay(@PathVariable UUID tripId, @RequestParam LocalDate date,
            @PageableDefault(size = 50) Pageable pageable) {
        return service.findDay(tripId, date, pageable);
    }

    @GetMapping("/{activityId}")
    ActivityResponse findById(@PathVariable UUID tripId, @PathVariable UUID activityId) {
        return service.findById(tripId, activityId);
    }

    @GetMapping("/map")
    ActivityMapPage findMap(@PathVariable UUID tripId, @RequestParam LocalDate date,
            @PageableDefault(size = 100) Pageable pageable) {
        return service.findMap(tripId, date, pageable);
    }
}
