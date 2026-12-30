package com.traveldna.backend.model;

import java.util.List;

public record TripGroupPage(TripMemberResponse owner, TripMemberResponse self, List<TripMemberResponse> items, int page, int size,
                            boolean hasNext, long totalElements, int totalPages) {}
