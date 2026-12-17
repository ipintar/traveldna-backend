package com.traveldna.backend.service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import com.traveldna.backend.configuration.GeoapifyProperties;

final class PlaceSearchLimiter {
    private final Clock clock;
    private final int dailyLimit;
    private final long intervalMillis;
    private LocalDate day;
    private int used;
    private long nextRequestAt = Long.MIN_VALUE;

    PlaceSearchLimiter(GeoapifyProperties settings, Clock clock) {
        this.clock = clock;
        dailyLimit = settings.dailyLimit();
        intervalMillis = (1000L + settings.requestsPerSecond() - 1) / settings.requestsPerSecond();
    }

    synchronized boolean acquire() {
        var now = clock.instant();
        var today = now.atZone(ZoneOffset.UTC).toLocalDate();
        if (!today.equals(day)) { day = today; used = 0; }
        if (used >= dailyLimit || now.toEpochMilli() < nextRequestAt) return false;
        used++;
        nextRequestAt = now.toEpochMilli() + intervalMillis;
        return true;
    }
}
