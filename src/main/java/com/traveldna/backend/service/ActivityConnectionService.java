package com.traveldna.backend.service;

import com.traveldna.backend.entity.ActivityConnection;
import com.traveldna.backend.model.ActivityConnectionRequest;
import com.traveldna.backend.model.ActivityPredecessor;
import com.traveldna.backend.model.CreateActivityRequest;
import com.traveldna.backend.model.TransportMode;
import com.traveldna.backend.model.TripChanged;
import org.springframework.context.ApplicationEventPublisher;
import com.traveldna.backend.repository.ActivityConnectionRepository;
import com.traveldna.backend.repository.ActivityRepository;
import com.traveldna.backend.repository.TripRepository;
import java.util.UUID;
import java.util.Locale;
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
    private final ApplicationEventPublisher events;
    private final TripAccess access;
    private final ActivityRepository activities;
    private final ActivityConnectionRepository connections;
    private final NotificationService notifications;

    @Transactional
    public void update(UUID tripId, UUID sourceId, ActivityConnectionRequest request) {
        // The same parent lock serializes schedule changes, deletion and connection validation.
        access.requireEditableForUpdate(tripId);
        var source = activities.findOneByIdAndTripId(sourceId, tripId).orElseThrow(
                () -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Activity not found"));
        if (source.getPlaceId() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A connection needs saved locations");
        }
        var following = activities.findFollowingLocatedActivity(tripId, source.getDate(), source.getStartTime(), sourceId, PageRequest.ofSize(1));
        if (following.isEmpty() || !following.getFirst().equals(request.targetActivityId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Refresh the map and choose the next located activity in this day");
        }
        var choice = setChoice(sourceId, request.targetActivityId(), request.mode());
        if (choice.changed()) notifications.record(tripId, sourceId, source.getDate(), "Travel updated",
                choice.before() == request.mode()
                    ? "Travel after “" + source.getName() + "” now connects to the next activity by " + modeLabel(request.mode()) + "."
                    : "Travel after “" + source.getName() + "”: " + modeLabel(choice.before()) + " → " + modeLabel(request.mode()) + ".");
        events.publishEvent(new TripChanged(tripId));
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

    public boolean applyIncoming(UUID targetId, CreateActivityRequest request) {
        var incoming = request.incomingConnection();
        return incoming != null && setChoice(incoming.sourceActivityId(), targetId, incoming.mode()).changed();
    }

    private record ChoiceChange(boolean changed, TransportMode before) {}

    private String modeLabel(TransportMode mode) { return mode == null ? "not set" : mode.name().toLowerCase(Locale.ROOT).replace('_', ' '); }

    private ChoiceChange setChoice(UUID sourceId, UUID targetId, TransportMode mode) {
        var existing = connections.findById(sourceId);
        var before = existing.map(ActivityConnection::getMode).orElse(null);
        if (mode == null && existing.isEmpty() || existing.isPresent() && mode == before && targetId.equals(existing.get().getTargetId()))
            return new ChoiceChange(false, before);
        if (mode == null) {
            existing.ifPresent(connections::delete);
        } else if (existing.isPresent()) {
            existing.get().update(targetId, mode);
        } else {
            connections.save(new ActivityConnection(sourceId, targetId, mode));
        }
        return new ChoiceChange(true, before);
    }
}
