package com.traveldna.backend.trip;

import java.time.LocalDate;
import java.util.UUID;

public record TripResponse(UUID id, String name, LocalDate startDate, LocalDate endDate) {
    static TripResponse from(Trip trip) {
        return new TripResponse(trip.getId(), trip.getName(), trip.getStartDate(), trip.getEndDate());
    }
}
