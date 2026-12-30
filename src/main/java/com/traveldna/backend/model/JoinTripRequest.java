package com.traveldna.backend.model;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

public record JoinTripRequest(@NotNull @Pattern(regexp = "[A-Za-z0-9_-]{43}") String code) {
    public JoinTripRequest { code = code == null ? null : code.strip(); }
    @Override public String toString() { return "JoinTripRequest(code=redacted)"; }
}
