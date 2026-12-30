package com.traveldna.backend.controller;

import com.traveldna.backend.model.JoinTripRequest;
import com.traveldna.backend.model.TripInvitationResponse;
import com.traveldna.backend.model.TripResponse;
import com.traveldna.backend.service.TripSharingService;
import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
public class TripSharingController {
    private final TripSharingService service;

    @PostMapping("/api/trips/{id}/invitation")
    @ResponseStatus(HttpStatus.CREATED)
    TripInvitationResponse create(@PathVariable UUID id) { return service.createInvitation(id); }

    @PostMapping("/api/trip-invitations/accept")
    TripResponse join(@Valid @RequestBody JoinTripRequest request) { return service.join(request); }

    @DeleteMapping("/api/trips/{id}/sharing")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void stop(@PathVariable UUID id) { service.stopSharing(id); }
}
