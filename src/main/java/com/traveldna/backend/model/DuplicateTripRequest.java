package com.traveldna.backend.model;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;

public record DuplicateTripRequest(@NotBlank @Size(max = 120) String name, @NotNull LocalDate startDate) {
    public DuplicateTripRequest { name = name == null ? null : name.strip(); }

    @AssertTrue(message = "Start date must be between years 1 and 9999")
    public boolean isStartDateValid() {
        return startDate == null || startDate.getYear() >= 1 && startDate.getYear() <= 9999;
    }
}
