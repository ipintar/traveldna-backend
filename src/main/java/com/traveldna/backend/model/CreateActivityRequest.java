package com.traveldna.backend.model;

import java.time.LocalDate;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record CreateActivityRequest(
        @NotNull LocalDate date,
        @NotBlank @Size(max = 120) String name,
        @NotBlank @Pattern(regexp = "(?:[01][0-9]|2[0-3]):[0-5][0-9]") String startTime,
        @Size(max = 1000) String notes,
        @Valid PlaceLocation location) {
    public CreateActivityRequest {
        name = name == null ? null : name.strip();
        notes = notes == null || notes.isBlank() ? null : notes.strip();
    }
}
