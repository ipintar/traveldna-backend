package com.traveldna.backend.service;

import com.traveldna.backend.entity.Trip;
import com.traveldna.backend.repository.TripRepository;
import com.traveldna.backend.repository.ActivityRepository;
import com.traveldna.backend.model.TripResponse;
import com.traveldna.backend.model.CreateTripRequest;
import com.traveldna.backend.model.TripPage;
import com.traveldna.backend.security.CurrentUser;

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
    private final TripRepository repository;
    private final ActivityRepository activities;
    private final TripAccess access;
    private final CurrentUser user;

    @Transactional
    public TripResponse create(CreateTripRequest request) {
        var trip = repository.save(new Trip(user.id(), request.name(), request.startDate(), request.endDate()));
        return TripResponse.from(trip);
    }

    @Transactional
    public TripResponse update(UUID id, CreateTripRequest request) {
        var trip = access.require(id, true);
        if ((!trip.getStartDate().equals(request.startDate()) || !trip.getEndDate().equals(request.endDate()))
                && (activities.existsByTripIdAndDateBefore(id, request.startDate())
                    || activities.existsByTripIdAndDateAfter(id, request.endDate()))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Existing activities fall outside these dates. Move or delete them before shortening the trip.");
        }
        trip.update(request.name(), request.startDate(), request.endDate());
        return TripResponse.from(trip);
    }

    public TripPage findAll(Pageable pageable) {
        if (pageable.getOffset() > Integer.MAX_VALUE) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Trip page offset is too large");
        var page = repository.findByOwnerId(user.id(), PageRequest.of(
                pageable.getPageNumber(), pageable.getPageSize(), Sort.by("startDate", "name", "id")));
        return new TripPage(page.stream().map(TripResponse::from).toList(),
                page.getNumber(), page.getSize(), page.hasNext(), page.getTotalElements(), page.getTotalPages());
    }
    @Transactional
    public void delete(UUID id) {
        var trip = access.require(id, true);
        activities.deleteAllForTrip(id);
        repository.delete(trip);
    }

    public Optional<TripResponse> findById(UUID id) {
        return repository.findByIdAndOwnerId(id, user.id()).map(TripResponse::from);
    }
}
