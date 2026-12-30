package com.traveldna.backend.configuration;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

@Configuration
public class NotificationCleanupConfiguration {
    @Bean
    ThreadPoolTaskScheduler taskScheduler() {
        // Keep WebSocket heartbeat/invalidation jobs separate from retention database work.
        var scheduler = new ThreadPoolTaskScheduler();
        scheduler.setPoolSize(1);
        scheduler.setThreadNamePrefix("live-updates-");
        return scheduler;
    }

    @Bean
    ThreadPoolTaskScheduler notificationCleanupScheduler() {
        var scheduler = new ThreadPoolTaskScheduler();
        scheduler.setPoolSize(1);
        scheduler.setThreadNamePrefix("notification-cleanup-");
        return scheduler;
    }
}
