package com.traveldna.backend.service;

import com.traveldna.backend.entity.Trip;
import com.traveldna.backend.repository.TripRepository;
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

    public Trip requireOwnerForUpdate(UUID id) {
        return trips.findOwnedForUpdate(id, user.id())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Trip not found"));
    }

    public Trip requireReadable(UUID id) {
        return trips.findReadable(id, user.id())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Trip not found"));
    }
}
