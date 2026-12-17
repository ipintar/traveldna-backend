package com.traveldna.backend.service;

import com.traveldna.backend.entity.Trip;
import com.traveldna.backend.repository.TripRepository;
import com.traveldna.backend.repository.ActivityRepository;
import com.traveldna.backend.model.TripResponse;
import com.traveldna.backend.model.CreateTripRequest;

import lombok.RequiredArgsConstructor;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Sort;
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

    @Transactional
    public TripResponse create(CreateTripRequest request) {
        var trip = repository.save(new Trip(request.name(), request.startDate(), request.endDate()));
        return TripResponse.from(trip);
    }

    @Transactional
    public TripResponse update(UUID id, CreateTripRequest request) {
        var trip = repository.findForUpdate(id).orElseThrow(
                () -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Trip not found"));
        if ((!trip.getStartDate().equals(request.startDate()) || !trip.getEndDate().equals(request.endDate()))
                && (activities.existsByTripIdAndDateBefore(id, request.startDate())
                    || activities.existsByTripIdAndDateAfter(id, request.endDate()))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Existing activities fall outside these dates. Move or delete them before shortening the trip.");
        }
        trip.update(request.name(), request.startDate(), request.endDate());
        return TripResponse.from(trip);
    }

    public List<TripResponse> findAll() {
        return repository.findAll(Sort.by("startDate", "name", "id")).stream()
                .map(TripResponse::from)
                .toList();
    }

    @Transactional
    public void delete(UUID id) {
        var trip = repository.findForUpdate(id).orElseThrow(
                () -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Trip not found"));
        activities.deleteAllForTrip(id);
        repository.delete(trip);
    }

    public Optional<TripResponse> findById(UUID id) {
        return repository.findById(id).map(TripResponse::from);
    }
}
