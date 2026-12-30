package com.traveldna.backend.model;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record NotificationResponse(long id, UUID tripId, String tripName, UUID activityId, LocalDate targetDate,
        String title, String message, Instant createdAt, boolean read) {}
