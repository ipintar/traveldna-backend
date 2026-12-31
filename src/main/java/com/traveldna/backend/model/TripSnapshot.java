package com.traveldna.backend.model;
import java.time.Instant;
import java.util.List;
public record TripSnapshot(TripResponse trip, List<ActivityResponse> activities, Instant savedAt) {}
