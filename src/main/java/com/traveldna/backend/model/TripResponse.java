package com.traveldna.backend.model;

import com.traveldna.backend.entity.Trip;

import java.time.LocalDate;
import java.util.UUID;

public record TripResponse(UUID id, String name, LocalDate startDate, LocalDate endDate) {
    public static TripResponse from(Trip trip) {
        return new TripResponse(trip.getId(), trip.getName(), trip.getStartDate(), trip.getEndDate());
    }
}
