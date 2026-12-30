package com.traveldna.backend.model;

import java.time.Instant;

public record TripInvitationResponse(String code, Instant expiresAt) {
    @Override public String toString() { return "TripInvitationResponse(expiresAt=" + expiresAt + ")"; }
}
