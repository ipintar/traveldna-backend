package com.traveldna.backend.model;

import com.traveldna.backend.entity.TripActivity;
import java.time.LocalDate;
import java.util.UUID;

public record ActivityResponse(UUID id, LocalDate date, String name, String startTime, String notes) {
    public static ActivityResponse from(TripActivity activity) {
        return new ActivityResponse(activity.getId(), activity.getDate(), activity.getName(),
                activity.getStartTime().toString(), activity.getNotes());
    }
}
