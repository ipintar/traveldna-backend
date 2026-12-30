package com.traveldna.backend.service;

import com.traveldna.backend.model.UserNotificationsChanged;
import com.traveldna.backend.repository.NotificationRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.HashSet;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class NotificationRetentionService {
    private static final Duration READ_RETENTION = Duration.ofDays(30);
    private static final Duration DISMISSED_RETENTION = Duration.ofDays(7);
    private static final int BATCH_SIZE = 500;
    private final NotificationRepository repository;
    private final ApplicationEventPublisher events;

    @Transactional
    public boolean deleteExpiredBatch(Instant now) {
        var read = repository.deleteReadBefore(now.minus(READ_RETENTION), BATCH_SIZE);
        var dismissed = repository.deleteDismissedBefore(now.minus(DISMISSED_RETENTION), BATCH_SIZE);
        var candidates = new HashSet<Long>();
        var affectedUsers = new HashSet<UUID>();
        for (var receipt : read) { candidates.add(receipt.notificationId()); affectedUsers.add(receipt.userId()); }
        for (var receipt : dismissed) { candidates.add(receipt.notificationId()); affectedUsers.add(receipt.userId()); }
        repository.deleteUnreferencedNotifications(candidates);
        affectedUsers.forEach(user -> events.publishEvent(new UserNotificationsChanged(user)));
        return read.size() == BATCH_SIZE || dismissed.size() == BATCH_SIZE;
    }
}
