package com.traveldna.backend.model;

import java.util.List;

public record NotificationPage(List<NotificationResponse> items, int page, int size, boolean hasNext,
        long totalElements, int totalPages, long unreadCount) {}
