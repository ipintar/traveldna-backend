package com.traveldna.backend.model;

import jakarta.validation.constraints.NotNull;

public record ChecklistCompletionRequest(@NotNull Boolean completed) {}
