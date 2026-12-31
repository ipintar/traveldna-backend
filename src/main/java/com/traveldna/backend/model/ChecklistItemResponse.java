package com.traveldna.backend.model;

import com.traveldna.backend.entity.ChecklistItem;
import java.util.UUID;

public record ChecklistItemResponse(UUID id, String text, boolean completed) {
    public static ChecklistItemResponse from(ChecklistItem item) {
        return new ChecklistItemResponse(item.getId(), item.getText(), item.isCompleted());
    }
}
