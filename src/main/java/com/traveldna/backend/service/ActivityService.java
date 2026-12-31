package com.traveldna.backend.service;

import com.traveldna.backend.entity.TripActivity;
import com.traveldna.backend.repository.ActivityRepository;
import com.traveldna.backend.model.ActivityResponse;
import com.traveldna.backend.model.ActivityMapPage;
import com.traveldna.backend.model.ActivityPage;
import com.traveldna.backend.model.CreateActivityRequest;
import com.traveldna.backend.model.ActivityOverlapRequest;
import com.traveldna.backend.model.ActivityOverlaps;
import com.traveldna.backend.model.ActivityPredecessor;
import com.traveldna.backend.model.ActivityPredecessorRequest;
import com.traveldna.backend.model.TripChanged;
import org.springframework.context.ApplicationEventPublisher;

import lombok.RequiredArgsConstructor;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import java.util.List;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@RequiredArgsConstructor
@Service
@Transactional(readOnly = true)
public class ActivityService {
    private final ApplicationEventPublisher events;
    private final TripAccess access;
    private final ActivityRepository activities;
    private final ActivityConnectionService connections;
    private final NotificationService notifications;

    @Transactional
    public ActivityResponse create(UUID tripId, CreateActivityRequest request) {
        requireTripDay(tripId, request.date(), true);
        connections.validateIncoming(tripId, null, request);
        var activity = new TripActivity(tripId, request.date(), request.name(), LocalTime.parse(request.startTime()), request.notes(),
                request.durationMinutes(), request.category(), request.link());
        applyLocation(activity, request);
        activities.save(activity);
        if (request.incomingConnection() != null) {
            activities.flush();
            connections.applyIncoming(activity.getId(), request);
        }
        notifications.record(tripId, activity.getId(), activity.getDate(), "Activity added",
                "“" + activity.getName() + "” added for " + activity.getDate() + " at " + activity.getStartTime() + ".");
        events.publishEvent(new TripChanged(tripId));
        return ActivityResponse.from(activity);
    }

    @Transactional
    public ActivityResponse update(UUID tripId, UUID activityId, CreateActivityRequest request) {
        requireTripDay(tripId, request.date(), true);
        var activity = requireActivity(tripId, activityId);
        var before = ActivityResponse.from(activity);
        connections.validateIncoming(tripId, activityId, request);
        activity.update(request.date(), request.name(), LocalTime.parse(request.startTime()), request.notes(),
                request.durationMinutes(), request.category(), request.link());
        applyLocation(activity, request);
        var travelChanged = connections.applyIncoming(activityId, request);
        notifications.activityUpdated(tripId, before, ActivityResponse.from(activity), travelChanged);
        events.publishEvent(new TripChanged(tripId));
        return ActivityResponse.from(activity);
    }

    @Transactional
    public void delete(UUID tripId, UUID activityId) {
        access.requireEditableForUpdate(tripId);
        var activity = requireActivity(tripId, activityId);
        notifications.record(tripId, null, activity.getDate(), "Activity deleted",
                "“" + activity.getName() + "” removed from " + activity.getDate() + " at " + activity.getStartTime() + ".");
        activities.delete(activity);
        events.publishEvent(new TripChanged(tripId));
    }

    private void applyLocation(TripActivity activity, CreateActivityRequest request) {
        var location = request.location();
        if (location == null) activity.setLocation(null, null, null, null, null);
        else activity.setLocation(location.placeId(), location.name(), location.address(), location.latitude(), location.longitude());
    }

    private TripActivity requireActivity(UUID tripId, UUID activityId) {
        return activities.findByIdAndTripId(activityId, tripId).orElseThrow(
                () -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Activity not found"));
    }

    public ActivityResponse findById(UUID tripId, UUID activityId) {
        access.requireReadable(tripId);
        return activities.findOneByIdAndTripId(activityId, tripId).map(ActivityResponse::from).orElseThrow(
                () -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Activity not found"));
    }

    public ActivityPage findDay(UUID tripId, LocalDate date, Pageable pageable) {
        if (pageable.getOffset() > Integer.MAX_VALUE) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Activity page offset is too large");
        }
        requireTripDay(tripId, date, false);
        var slice = activities.findByTripIdAndDate(tripId, date,
                PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(), Sort.by("startTime", "id")));
        return new ActivityPage(slice.stream().map(ActivityResponse::from).toList(),
                slice.getNumber(), slice.getSize(), slice.hasNext());
    }

    public ActivityMapPage findMap(UUID tripId, LocalDate date, Pageable pageable) {
        if (pageable.getOffset() > Integer.MAX_VALUE) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Activity page offset is too large");
        }
        requireTripDay(tripId, date, false);
        var slice = activities.findMapPoints(tripId, date,
                PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(), Sort.by("startTime", "id")));
        return new ActivityMapPage(date, slice.getContent(),
                slice.getNumber(), slice.getSize(), slice.hasNext());
    }

    public ActivityOverlaps findOverlaps(UUID tripId, ActivityOverlapRequest request) {
        requireTripDay(tripId, request.date(), false);
        if (request.excludeActivityId() != null && !activities.existsByIdAndTripId(request.excludeActivityId(), tripId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Activity not found");
        }
        if (request.durationMinutes() == null) return new ActivityOverlaps(List.of(), false);
        var start = request.date().atTime(LocalTime.parse(request.startTime()));
        var end = start.plusMinutes(request.durationMinutes());
        var matches = activities.findOverlaps(tripId, request.date().minusDays(1), end.toLocalDate(),
                start, end, request.excludeActivityId());
        return new ActivityOverlaps(matches.stream().limit(5).map(ActivityOverlaps.Item::from).toList(), matches.size() > 5);
    }

    public ActivityPredecessor findPrevious(UUID tripId, ActivityPredecessorRequest request) {
        requireTripDay(tripId, request.date(), false);
        if (request.excludeActivityId() != null && !activities.existsByIdAndTripId(request.excludeActivityId(), tripId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Activity not found");
        }
        return connections.findPrevious(tripId, request.date(), LocalTime.parse(request.startTime()), request.excludeActivityId());
    }

    private void requireTripDay(UUID tripId, LocalDate date, boolean lockForWrite) {
        var trip = lockForWrite ? access.requireEditableForUpdate(tripId) : access.requireReadable(tripId);
        if (date.isBefore(trip.getStartDate()) || date.isAfter(trip.getEndDate())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Activity date must be within the trip");
        }
    }
}
