package com.traveldna.backend.service;

import com.traveldna.backend.entity.ActivityConnection;
import com.traveldna.backend.model.ActivityConnectionRequest;
import com.traveldna.backend.model.ActivityPredecessor;
import com.traveldna.backend.model.CreateActivityRequest;
import com.traveldna.backend.model.TransportMode;
import com.traveldna.backend.repository.ActivityConnectionRepository;
import com.traveldna.backend.repository.ActivityRepository;
import com.traveldna.backend.repository.TripRepository;
import java.util.UUID;
import java.time.LocalDate;
import java.time.LocalTime;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@RequiredArgsConstructor
@Service
public class ActivityConnectionService {
    private final TripRepository trips;
    private final ActivityRepository activities;
    private final ActivityConnectionRepository connections;

    @Transactional
    public void update(UUID tripId, UUID sourceId, ActivityConnectionRequest request) {
        // The same parent lock serializes schedule changes, deletion and connection validation.
        trips.findForUpdate(tripId).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Trip not found"));
        var source = activities.findOneByIdAndTripId(sourceId, tripId).orElseThrow(
                () -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Activity not found"));
        if (source.getPlaceId() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A connection needs saved locations");
        }
        var following = activities.findFollowingLocatedActivity(tripId, source.getDate(), source.getStartTime(), sourceId, PageRequest.ofSize(1));
        if (following.isEmpty() || !following.getFirst().equals(request.targetActivityId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Refresh the map and choose the next located activity in this day");
        }
        setChoice(sourceId, request.targetActivityId(), request.mode());
    }

    public ActivityPredecessor findPrevious(UUID tripId, LocalDate date, LocalTime time, UUID excludeId) {
        // A new activity has no stable UUID tie-breaker yet; do not guess an incoming pair at a tied time.
        if (excludeId == null && activities.existsByTripIdAndDateAndStartTimeAndPlaceIdIsNotNull(tripId, date, time)) {
            return new ActivityPredecessor(null, true);
        }
        var matches = activities.findPreviousLocatedActivity(tripId, date, time, excludeId, PageRequest.ofSize(1));
        return new ActivityPredecessor(matches.isEmpty() ? null : matches.getFirst(), false);
    }

    // Called inside ActivityService's write transaction after it locks the trip, before changing the activity.
    public void validateIncoming(UUID tripId, UUID activityId, CreateActivityRequest request) {
        if (request.incomingConnection() == null) return;
        if (request.location() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Incoming travel needs a saved location");
        }
        var context = findPrevious(tripId, request.date(), LocalTime.parse(request.startTime()), activityId);
        if (context.ambiguous() || context.previous() == null || !context.previous().id().equals(request.incomingConnection().sourceActivityId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "The previous activity changed. Check incoming travel again");
        }
    }

    public void applyIncoming(UUID targetId, CreateActivityRequest request) {
        var incoming = request.incomingConnection();
        if (incoming != null) setChoice(incoming.sourceActivityId(), targetId, incoming.mode());
    }

    private void setChoice(UUID sourceId, UUID targetId, TransportMode mode) {
        var existing = connections.findById(sourceId);
        if (mode == null) {
            existing.ifPresent(connections::delete);
        } else if (existing.isPresent()) {
            existing.get().update(targetId, mode);
        } else {
            connections.save(new ActivityConnection(sourceId, targetId, mode));
        }
    }
}
