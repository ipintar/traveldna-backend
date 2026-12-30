package com.traveldna.backend.model;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record JoinTripRequest(@NotNull @Pattern(regexp = "[A-Za-z0-9_-]{43}") String code,
        @Size(max = 80) @Pattern(regexp = "[^\\p{Cntrl}]*") String displayName) {
    public JoinTripRequest {
        code = code == null ? null : code.strip();
        displayName = displayName == null || displayName.isBlank() ? null : displayName.strip();
    }
    @Override public String toString() { return "JoinTripRequest(code=redacted)"; }
}
