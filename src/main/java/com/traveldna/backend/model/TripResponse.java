package com.traveldna.backend.model;

import com.traveldna.backend.entity.Trip;

import java.time.LocalDate;
import java.util.UUID;

public record TripResponse(UUID id, String name, LocalDate startDate, LocalDate endDate, TripRole access) {
    public static TripResponse from(Trip trip) {
        return from(trip, TripRole.OWNER);
    }
    public static TripResponse from(Trip trip, TripRole access) {
        return new TripResponse(trip.getId(), trip.getName(), trip.getStartDate(), trip.getEndDate(), access);
    }
}
