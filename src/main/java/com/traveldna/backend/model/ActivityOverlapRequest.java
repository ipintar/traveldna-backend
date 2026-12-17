package com.traveldna.backend.model;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.time.LocalDate;
import java.util.UUID;

public record ActivityOverlapRequest(
        @NotNull LocalDate date,
        @NotBlank @Pattern(regexp = "(?:[01][0-9]|2[0-3]):[0-5][0-9]") String startTime,
        @Min(1) @Max(1440) Integer durationMinutes,
        UUID excludeActivityId) {}
