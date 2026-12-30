package com.traveldna.backend.service;

import com.traveldna.backend.model.ActivityResponse;
import com.traveldna.backend.model.NotificationPage;
import com.traveldna.backend.model.NotificationPublished;
import com.traveldna.backend.model.NotificationResponse;
import com.traveldna.backend.model.UnreadNotifications;
import com.traveldna.backend.model.UserNotificationsChanged;
import com.traveldna.backend.model.TripResponse;
import com.traveldna.backend.model.PlaceLocation;
import com.traveldna.backend.repository.NotificationRepository;
import com.traveldna.backend.security.CurrentUser;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Objects;
import java.util.Locale;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class NotificationService {
    private final NotificationRepository repository;
    private final CurrentUser user;
    private final ApplicationEventPublisher events;

    @Transactional(propagation = Propagation.MANDATORY)
    public void record(UUID trip, UUID activity, LocalDate date, String title, String message) {
        repository.insert(trip, user.id(), activity, date, title, message).ifPresent(id -> {
            repository.addRecipients(id, trip, user.id());
            events.publishEvent(new NotificationPublished(id));
        });
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void activityUpdated(UUID trip, ActivityResponse before, ActivityResponse after, boolean travelChanged) {
        var changes = new ArrayList<String>();
        if (!before.name().equals(after.name())) changes.add("Name: “" + before.name() + "” → “" + after.name() + "”.");
        if (!before.date().equals(after.date())) changes.add("Day: " + before.date() + " → " + after.date() + ".");
        if (!before.startTime().equals(after.startTime())) changes.add("Time: " + before.startTime() + " → " + after.startTime() + ".");
        if (!Objects.equals(before.durationMinutes(), after.durationMinutes())) changes.add("Duration: " + duration(before.durationMinutes()) + " → " + duration(after.durationMinutes()) + ".");
        if (before.category() != after.category()) changes.add("Category: " + value(before.category()) + " → " + value(after.category()) + ".");
        if (!sameLocation(before.location(), after.location())) changes.add("Location: " + (after.location() == null ? "removed" : after.location().name()) + ".");
        if (!Objects.equals(before.notes(), after.notes())) changes.add("Notes updated.");
        if (!Objects.equals(before.link(), after.link())) changes.add(after.link() == null ? "Link removed." : "Link updated.");
        if (travelChanged) changes.add("Travel from the previous activity updated.");
        if (!changes.isEmpty()) record(trip, after.id(), after.date(), before.date().equals(after.date()) ? "Activity updated" : "Activity moved",
                "“" + after.name() + "” — " + String.join(" ", changes));
    }

    private String duration(Integer minutes) { return minutes == null ? "not set" : minutes + " min"; }
    private String value(Object value) { return value == null ? "not set" : value.toString().toLowerCase(Locale.ROOT).replace('_', ' '); }

    private boolean sameLocation(PlaceLocation before, PlaceLocation after) {
        if (before == null || after == null) return before == after;
        return before.placeId().equals(after.placeId()) && before.name().equals(after.name()) && before.address().equals(after.address())
                && before.latitude().compareTo(after.latitude()) == 0 && before.longitude().compareTo(after.longitude()) == 0;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void tripUpdated(UUID trip, TripResponse before, TripResponse after) {
        var changes = new ArrayList<String>();
        if (!before.name().equals(after.name())) changes.add("Name: “" + before.name() + "” → “" + after.name() + "”.");
        if (!before.startDate().equals(after.startDate()) || !before.endDate().equals(after.endDate()))
            changes.add("Dates: " + before.startDate() + " – " + before.endDate() + " → " + after.startDate() + " – " + after.endDate() + ".");
        if (!changes.isEmpty()) record(trip, null, after.startDate(), "Trip updated", String.join(" ", changes));
    }

    public NotificationPage page(Pageable page, boolean unreadOnly) {
        if (page.getOffset() > Integer.MAX_VALUE) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Page offset is too large");
        var counts = repository.counts(user.id(), unreadOnly);
        var items = repository.page(user.id(), page.getPageSize(), page.getOffset(), unreadOnly);
        return new NotificationPage(items, page.getPageNumber(), page.getPageSize(), page.getOffset() + items.size() < counts.total(),
                counts.total(), (int) Math.ceilDiv(counts.total(), page.getPageSize()), counts.unread());
    }

    public UnreadNotifications unread() { return new UnreadNotifications(repository.unreadCount(user.id())); }

    @Transactional
    public NotificationResponse read(long id) {
        requireReceipt(id);
        var item = repository.findVisible(id, user.id()).orElseThrow(this::notFound);
        if (!item.read()) {
            repository.markRead(id, user.id());
            events.publishEvent(new UserNotificationsChanged(user.id()));
        }
        return new NotificationResponse(item.id(), item.tripId(), item.tripName(), item.activityId(), item.targetDate(),
                item.title(), item.message(), item.createdAt(), true);
    }

    @Transactional
    public void dismiss(long id) {
        requireReceipt(id);
        repository.dismiss(id, user.id());
        events.publishEvent(new UserNotificationsChanged(user.id()));
    }

    private void requireReceipt(long id) { if (!repository.lockReceipt(id, user.id())) throw notFound(); }
    private ResponseStatusException notFound() { return new ResponseStatusException(HttpStatus.NOT_FOUND, "Notification is no longer available"); }
}
