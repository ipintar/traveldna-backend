package com.traveldna.backend.model;

import jakarta.validation.constraints.NotNull;
import java.util.UUID;

public record ActivityConnectionRequest(@NotNull UUID targetActivityId, TransportMode mode) {}
