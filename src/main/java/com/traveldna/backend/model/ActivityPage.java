package com.traveldna.backend.model;

import java.util.List;

public record ActivityPage(List<ActivityResponse> items, int page, int size, boolean hasNext) {}
