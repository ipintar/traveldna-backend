package com.traveldna.backend.model;

import java.time.LocalDate;
import java.util.List;

public record ActivityMapPage(LocalDate date, List<ActivityMapPoint> items, int page, int size, boolean hasNext) {}
