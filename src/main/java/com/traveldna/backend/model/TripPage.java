package com.traveldna.backend.model;

import java.util.List;

public record TripPage(List<TripResponse> items, int page, int size, boolean hasNext, long totalElements, int totalPages) {}
