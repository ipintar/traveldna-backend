package com.traveldna.backend.model;

import java.util.UUID;

public record TripMemberResponse(UUID userId, String displayName, TripRole role, boolean currentUser) {}
