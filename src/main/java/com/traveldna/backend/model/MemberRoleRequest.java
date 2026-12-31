package com.traveldna.backend.model;

import jakarta.validation.constraints.NotNull;

public record MemberRoleRequest(@NotNull TripRole role) {}
