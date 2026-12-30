package com.traveldna.backend.service;

import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "notifications.cleanup.enabled", havingValue = "true", matchIfMissing = true)
public class NotificationCleanupTask {
    private static final int MAX_BATCHES = 10;
    private final NotificationRetentionService retention;

    @Scheduled(fixedDelay = 3_600_000, initialDelay = 60_000, scheduler = "notificationCleanupScheduler")
    public void deleteExpiredNotifications() {
        var now = Instant.now();
        // Each proxy call commits a small transaction; a backlog continues on the next hourly run.
        for (var batch = 0; batch < MAX_BATCHES; batch++) if (!retention.deleteExpiredBatch(now)) break;
    }
}
