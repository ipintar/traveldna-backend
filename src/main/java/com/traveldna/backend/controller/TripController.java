package com.traveldna.backend.controller;

import com.traveldna.backend.model.TripResponse;
import com.traveldna.backend.model.CreateTripRequest;
import com.traveldna.backend.model.TripPage;
import com.traveldna.backend.model.DuplicateTripRequest;
import com.traveldna.backend.model.TripScope;
import org.springframework.web.bind.annotation.RequestParam;
import com.traveldna.backend.service.TripService;

import lombok.RequiredArgsConstructor;

import java.util.UUID;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

@RequiredArgsConstructor
@RestController
@RequestMapping("/api/trips")
public class TripController {
    private final TripService service;

    @PostMapping
    ResponseEntity<TripResponse> create(@Valid @RequestBody CreateTripRequest request) {
        var trip = service.create(request);
        var location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}").buildAndExpand(trip.id()).toUri();
        return ResponseEntity.created(location).body(trip);
    }

    @GetMapping
    TripPage findAll(@PageableDefault(size = 20) Pageable pageable,
            @RequestParam(defaultValue = "OWNED") TripScope scope) {
        return service.findAll(pageable, scope);
    }

    @PostMapping("/{id}/duplicate")
    ResponseEntity<TripResponse> duplicate(@PathVariable UUID id, @Valid @RequestBody DuplicateTripRequest request) {
        var trip = service.duplicate(id, request);
        var location = ServletUriComponentsBuilder.fromCurrentContextPath()
                .path("/api/trips/{id}").buildAndExpand(trip.id()).toUri();
        return ResponseEntity.created(location).body(trip);
    }

    @PutMapping("/{id}")
    TripResponse update(@PathVariable UUID id, @Valid @RequestBody CreateTripRequest request) {
        return service.update(id, request);
    }

    @DeleteMapping("/{id}")
    ResponseEntity<Void> delete(@PathVariable UUID id) {
        service.delete(id);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/{id}")
    TripResponse findById(@PathVariable UUID id) {
        return service.findById(id).orElseThrow(
                () -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Trip not found"));
    }
}
