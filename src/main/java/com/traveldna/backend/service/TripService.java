package com.traveldna.backend.service;

import com.traveldna.backend.entity.Trip;
import com.traveldna.backend.repository.TripRepository;
import com.traveldna.backend.repository.ActivityRepository;
import com.traveldna.backend.model.TripResponse;
import com.traveldna.backend.model.CreateTripRequest;
import com.traveldna.backend.model.TripPage;
import com.traveldna.backend.security.CurrentUser;
import com.traveldna.backend.repository.TripDuplicationRepository;
import com.traveldna.backend.model.DuplicateTripRequest;
import com.traveldna.backend.model.TripRole;
import com.traveldna.backend.model.TripScope;
import com.traveldna.backend.model.TripChanged;
import org.springframework.context.ApplicationEventPublisher;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

import lombok.RequiredArgsConstructor;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Sort;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@RequiredArgsConstructor
@Service
@Transactional(readOnly = true)
public class TripService {
    private final ApplicationEventPublisher events;
    private final TripRepository repository;
    private final ActivityRepository activities;
    private final TripAccess access;
    private final CurrentUser user;
    private final TripDuplicationRepository duplication;
    private final NotificationService notifications;

    @Transactional
    public TripResponse create(CreateTripRequest request) {
        var trip = repository.save(new Trip(user.id(), request.name(), request.startDate(), request.endDate()));
        return TripResponse.from(trip);
    }

    @Transactional
    public TripResponse duplicate(UUID id, DuplicateTripRequest request) {
        var source = access.requireOwnerForUpdate(id);
        LocalDate end;
        try {
            end = request.startDate().plusDays(ChronoUnit.DAYS.between(source.getStartDate(), source.getEndDate()));
            if (end.getYear() < 1 || end.getYear() > 9999) throw new DateTimeException("Unsupported end date");
        } catch (DateTimeException | ArithmeticException invalid) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The copied trip would end outside years 1 to 9999");
        }
        var copy = repository.saveAndFlush(new Trip(user.id(), request.name(), request.startDate(), end));
        duplication.copyContents(source.getId(), copy.getId(),
                Math.toIntExact(ChronoUnit.DAYS.between(source.getStartDate(), request.startDate())));
        return TripResponse.from(copy);
    }

    @Transactional
    public TripResponse update(UUID id, CreateTripRequest request) {
        var trip = access.requireOwnerForUpdate(id);
        if ((!trip.getStartDate().equals(request.startDate()) || !trip.getEndDate().equals(request.endDate()))
                && (activities.existsByTripIdAndDateBefore(id, request.startDate())
                    || activities.existsByTripIdAndDateAfter(id, request.endDate()))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Existing activities fall outside these dates. Move or delete them before shortening the trip.");
        }
        var before = TripResponse.from(trip);
        trip.update(request.name(), request.startDate(), request.endDate());
        notifications.tripUpdated(id, before, TripResponse.from(trip));
        events.publishEvent(new TripChanged(id));
        return TripResponse.from(trip);
    }

    public TripPage findAll(Pageable pageable, TripScope scope) {
        if (pageable.getOffset() > Integer.MAX_VALUE) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Trip page offset is too large");
        var page = scope == TripScope.SHARED
                ? repository.findShared(user.id(), PageRequest.of(pageable.getPageNumber(), pageable.getPageSize()))
                : repository.findByOwnerId(user.id(), PageRequest.of(
                    pageable.getPageNumber(), pageable.getPageSize(), Sort.by("startDate", "name", "id")));
        var role = scope == TripScope.SHARED ? TripRole.VIEWER : TripRole.OWNER;
        return new TripPage(page.stream().map(trip -> TripResponse.from(trip, role)).toList(),
                page.getNumber(), page.getSize(), page.hasNext(), page.getTotalElements(), page.getTotalPages());
    }
    @Transactional
    public void delete(UUID id) {
        var trip = access.requireOwnerForUpdate(id);
        activities.deleteAllForTrip(id);
        repository.delete(trip);
        events.publishEvent(new TripChanged(id, true));
    }

    public Optional<TripResponse> findById(UUID id) {
        return repository.findReadable(id, user.id()).map(trip -> TripResponse.from(trip,
                user.id().equals(trip.getOwnerId()) ? TripRole.OWNER : TripRole.VIEWER));
    }
}
