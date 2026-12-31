package com.traveldna.backend.model;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record ChecklistItemRequest(@NotBlank @Size(max = 200) @Pattern(regexp = "[^\\p{Cntrl}]*") String text) {
    public ChecklistItemRequest { text = text == null ? null : text.strip(); }
}
