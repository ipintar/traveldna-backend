package com.traveldna.backend.model;

import java.util.UUID;

/** An invalidation signal published inside a write transaction and delivered only after commit. */
public record TripChanged(UUID tripId, boolean accessChanged) {
    public TripChanged(UUID tripId) { this(tripId, false); }
}
