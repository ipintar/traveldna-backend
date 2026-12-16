package com.traveldna.backend.service;

import com.traveldna.backend.entity.Trip;
import com.traveldna.backend.repository.TripRepository;
import com.traveldna.backend.model.TripResponse;
import com.traveldna.backend.model.CreateTripRequest;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class TripService {
    private final TripRepository repository;

    TripService(TripRepository repository) {
        this.repository = repository;
    }

    @Transactional
    public TripResponse create(CreateTripRequest request) {
        var trip = repository.save(new Trip(request.name(), request.startDate(), request.endDate()));
        return TripResponse.from(trip);
    }

    public List<TripResponse> findAll() {
        return repository.findAll(Sort.by("startDate", "name", "id")).stream()
                .map(TripResponse::from)
                .toList();
    }

    public Optional<TripResponse> findById(UUID id) {
        return repository.findById(id).map(TripResponse::from);
    }
}
