package com.traveldna.backend.controller;

import com.traveldna.backend.model.JoinTripRequest;
import com.traveldna.backend.model.TripInvitationResponse;
import com.traveldna.backend.model.TripResponse;
import com.traveldna.backend.model.TripGroupPage;
import com.traveldna.backend.model.MemberNameRequest;
import com.traveldna.backend.model.MemberRoleRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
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

    @GetMapping("/api/trips/{id}/group")
    TripGroupPage group(@PathVariable UUID id, @PageableDefault(size = 20) Pageable pageable) { return service.group(id, pageable); }

    @DeleteMapping("/api/trips/{id}/members/me")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void leave(@PathVariable UUID id) { service.leave(id); }

    @PutMapping("/api/trips/{id}/members/me")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void rename(@PathVariable UUID id, @Valid @RequestBody MemberNameRequest request) { service.rename(id, request); }

    @PutMapping("/api/trips/{id}/members/{memberId}/role")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void role(@PathVariable UUID id, @PathVariable UUID memberId, @Valid @RequestBody MemberRoleRequest request) {
        service.changeRole(id, memberId, request);
    }

    @DeleteMapping("/api/trips/{id}/members/{memberId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void remove(@PathVariable UUID id, @PathVariable UUID memberId) { service.removeMember(id, memberId); }
}
