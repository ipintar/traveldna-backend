package com.traveldna.backend.controller;

import com.traveldna.backend.model.NotificationPage;
import com.traveldna.backend.model.NotificationResponse;
import com.traveldna.backend.model.UnreadNotifications;
import com.traveldna.backend.service.NotificationService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/notifications")
@RequiredArgsConstructor
public class NotificationController {
    private final NotificationService service;

    @GetMapping
    NotificationPage page(@PageableDefault(size = 20) Pageable pageable,
            @RequestParam(defaultValue = "true") boolean unreadOnly) { return service.page(pageable, unreadOnly); }

    @GetMapping("/unread-count")
    UnreadNotifications unread() { return service.unread(); }

    @PutMapping("/{id}/read")
    NotificationResponse read(@PathVariable long id) { return service.read(id); }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void dismiss(@PathVariable long id) { service.dismiss(id); }
}
