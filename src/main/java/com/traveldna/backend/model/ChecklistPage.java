package com.traveldna.backend.model;

import java.util.List;

public record ChecklistPage(List<ChecklistItemResponse> items, int page, int size, boolean hasNext,
        long totalElements, int totalPages) {}
