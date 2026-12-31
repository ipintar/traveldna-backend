package com.traveldna.backend.service;
import com.traveldna.backend.model.ActivityResponse;
import com.traveldna.backend.model.TripResponse;
import com.traveldna.backend.model.TripSnapshot;
import com.traveldna.backend.repository.ActivityRepository;
import java.time.Instant;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
@Service
@RequiredArgsConstructor
public class TripSnapshotService {
    private final TripAccess access;
    private final ActivityRepository activities;
    @Transactional(readOnly=true,isolation=Isolation.REPEATABLE_READ)
    public TripSnapshot snapshot(UUID id) {
        var trip=access.requireReadable(id);
        var page=activities.findByTripId(id,PageRequest.of(0,500,Sort.by("date","startTime","id")));
        if(page.hasNext()) throw new ResponseStatusException(HttpStatus.CONFLICT,"Offline/export supports at most 500 activities per trip");
        return new TripSnapshot(TripResponse.from(trip,access.role(trip)),page.stream().map(ActivityResponse::from).toList(),Instant.now());
    }
}
