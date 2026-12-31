package com.traveldna.backend.service;

import com.traveldna.backend.entity.Trip;
import com.traveldna.backend.repository.TripRepository;
import com.traveldna.backend.repository.TripSharingRepository;
import com.traveldna.backend.model.TripRole;
import com.traveldna.backend.security.CurrentUser;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
@RequiredArgsConstructor
public class TripAccess {
    private final TripRepository trips;
    private final CurrentUser user;
    private final TripSharingRepository sharing;

    public Trip requireOwnerForUpdate(UUID id) {
        return trips.findOwnedForUpdate(id, user.id())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Trip not found"));
    }

    public TripRole role(Trip trip) {
        if (user.id().equals(trip.getOwnerId())) return TripRole.OWNER;
        return sharing.member(trip.getId(), user.id()).orElseThrow(
                () -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Trip not found")).role();
    }

    public Trip requireEditableForUpdate(UUID id) {
        if (!trips.existsReadable(id, user.id()))
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Trip not found");
        // Role changes and all plan writes share this lock; recheck access after acquiring it.
        var trip = trips.findForUpdate(id).orElseThrow(
                () -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Trip not found"));
        if (role(trip) == TripRole.VIEWER) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Trip not found");
        return trip;
    }

    public Trip requireReadable(UUID id) {
        return trips.findReadable(id, user.id())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Trip not found"));
    }
}
