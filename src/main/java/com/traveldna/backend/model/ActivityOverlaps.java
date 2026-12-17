package com.traveldna.backend.model;

import com.traveldna.backend.entity.TripActivity;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public record ActivityOverlaps(List<Item> items, boolean hasMore) {
    public record Item(UUID id, LocalDate date, String name, String startTime, int durationMinutes) {
        public static Item from(TripActivity activity) {
            return new Item(activity.getId(), activity.getDate(), activity.getName(),
                    activity.getStartTime().toString(), activity.getDurationMinutes());
        }
    }
}
