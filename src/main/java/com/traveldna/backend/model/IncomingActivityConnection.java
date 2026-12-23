package com.traveldna.backend.model;

import jakarta.validation.constraints.NotNull;
import java.util.UUID;

public record IncomingActivityConnection(@NotNull UUID sourceActivityId, TransportMode mode) {}
