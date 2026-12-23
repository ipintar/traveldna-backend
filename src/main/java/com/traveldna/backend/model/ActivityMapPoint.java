package com.traveldna.backend.model;

import com.fasterxml.jackson.annotation.JsonFormat;
import java.math.BigDecimal;
import java.time.LocalTime;
import java.util.UUID;

public record ActivityMapPoint(UUID id, String name, @JsonFormat(pattern = "HH:mm") LocalTime startTime,
        Integer durationMinutes, String placeName, String address, BigDecimal latitude, BigDecimal longitude,
        UUID targetActivityId, TransportMode transportMode) {}
