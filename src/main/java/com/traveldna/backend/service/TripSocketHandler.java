package com.traveldna.backend.service;

import com.traveldna.backend.model.TripChanged;
import com.traveldna.backend.model.NotificationPublished;
import com.traveldna.backend.model.UserNotificationsChanged;
import com.traveldna.backend.repository.NotificationRepository;
import com.traveldna.backend.repository.TripRepository;
import com.traveldna.backend.repository.TripSharingRepository;
import jakarta.annotation.PreDestroy;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorService;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.web.socket.*;
import org.springframework.web.socket.handler.ConcurrentWebSocketSessionDecorator;
import org.springframework.web.socket.handler.TextWebSocketHandler;
import org.springframework.web.socket.server.HandshakeInterceptor;

@Component
@RequiredArgsConstructor
public class TripSocketHandler extends TextWebSocketHandler implements HandshakeInterceptor {
    private static final String CHANGED = "{\"type\":\"changed\"}";
    private static final String PING = "{\"type\":\"ping\"}";
    private final TripRepository trips;
    private final TripSharingRepository sharing;
    private final NotificationRepository notifications;
    private final Map<String, Connection> connections = new ConcurrentHashMap<>();
    private final Set<UUID> dirty = ConcurrentHashMap.newKeySet();
    private final ExecutorService sends = Executors.newVirtualThreadPerTaskExecutor();

    private static final class Connection {
        final UUID trip, user;
        final Instant expires;
        final WebSocketSession socket;
        final AtomicReference<String> pending = new AtomicReference<>();
        final AtomicBoolean sending = new AtomicBoolean();
        volatile Instant lastPong = Instant.now();

        Connection(UUID trip, UUID user, Instant expires, WebSocketSession socket) {
            this.trip = trip; this.user = user; this.expires = expires;
            this.socket = new ConcurrentWebSocketSessionDecorator(socket, 5_000, 4_096);
        }
    }

    @Override
    public boolean beforeHandshake(ServerHttpRequest request, ServerHttpResponse response,
            WebSocketHandler handler, Map<String, Object> attributes) {
        if (!(request.getPrincipal() instanceof JwtAuthenticationToken auth) || !auth.isAuthenticated()
                || auth.getToken().getExpiresAt() == null || !auth.getToken().getExpiresAt().isAfter(Instant.now())) {
            response.setStatusCode(HttpStatus.UNAUTHORIZED); return false;
        }
        try {
            var user = UUID.fromString(auth.getToken().getSubject());
            attributes.put("user", user);
            attributes.put("expires", auth.getToken().getExpiresAt());
            if (request.getURI().getPath().equals("/api/notifications/live/events")) return true;
            var parts = request.getURI().getPath().split("/");
            var trip = UUID.fromString(parts[3]);
            if (trips.findReadable(trip, user).isEmpty()) { response.setStatusCode(HttpStatus.NOT_FOUND); return false; }
            attributes.put("trip", trip); attributes.put("user", user);
            attributes.put("expires", auth.getToken().getExpiresAt());
            return true;
        } catch (IllegalArgumentException | IndexOutOfBoundsException invalid) {
            response.setStatusCode(HttpStatus.BAD_REQUEST); return false;
        }
    }

    @Override
    public void afterHandshake(ServerHttpRequest request, ServerHttpResponse response, WebSocketHandler handler, Exception exception) {}

    @Override
    public void afterConnectionEstablished(WebSocketSession session) throws Exception {
        var c = new Connection((UUID) session.getAttributes().get("trip"), (UUID) session.getAttributes().get("user"),
                (Instant) session.getAttributes().get("expires"), session);
        synchronized (connections) {
            // Bound single-instance memory usage and duplicate connections from the same account.
            if (connections.size() >= 1_000 || connections.values().stream().filter(it -> it.user.equals(c.user)).count() >= 5) {
                session.close(CloseStatus.SERVICE_OVERLOAD); return;
            }
            connections.put(session.getId(), c);
        }
        session.setTextMessageSizeLimit(64);
        session.setBinaryMessageSizeLimit(64);
        // Register before rechecking access: a concurrent removal cannot leave a missed subscription.
        if (c.trip != null && trips.findReadable(c.trip, c.user).isEmpty()) closeConnection(c, CloseStatus.POLICY_VIOLATION);
        else queueNotification(c, CHANGED);
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) throws Exception {
        var c = connections.get(session.getId());
        if (c != null && message.getPayload().equals("pong")) c.lastPong = Instant.now();
        else session.close(CloseStatus.POLICY_VIOLATION);
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) { connections.remove(session.getId()); }

    @Override
    public void handleTransportError(WebSocketSession session, Throwable error) throws Exception {
        connections.remove(session.getId()); session.close(CloseStatus.SERVER_ERROR);
    }

    @TransactionalEventListener
    public void changed(TripChanged event) {
        // No network I/O on the write transaction thread; bound the queue by active trip subscriptions.
        if (connections.values().stream().anyMatch(c -> event.tripId().equals(c.trip))) dirty.add(event.tripId());
        // Access revocation/deletion is rare; invalidate open inboxes without exposing trip identifiers.
        if (event.accessChanged()) connections.values().stream().filter(c -> c.trip == null).forEach(c -> queueNotification(c, CHANGED));
    }

    @TransactionalEventListener
    public void notificationPublished(NotificationPublished event) {
        var inboxes = connections.values().stream().filter(c -> c.trip == null).toList();
        if (inboxes.isEmpty()) return;
        try {
            var recipients = notifications.findLiveRecipients(event.notificationId(), inboxes.stream().map(c -> c.user).distinct().toList());
            inboxes.stream().filter(c -> recipients.contains(c.user)).forEach(c -> queueNotification(c, CHANGED));
        } catch (Exception unavailable) { inboxes.forEach(c -> closeConnection(c, CloseStatus.SERVER_ERROR)); }
    }

    @TransactionalEventListener
    public void userNotificationsChanged(UserNotificationsChanged event) {
        connections.values().stream().filter(c -> c.trip == null && c.user.equals(event.userId())).forEach(c -> queueNotification(c, CHANGED));
    }

    @Scheduled(fixedDelay = 150)
    public void flushChanges() {
        for (var trip : Set.copyOf(dirty)) {
            dirty.remove(trip);
            var subscribers = connections.values().stream().filter(c -> trip.equals(c.trip)).toList();
            if (subscribers.isEmpty()) continue;
            try {
                var users = subscribers.stream().map(c -> c.user).distinct().toList();
                // One bounded permission query per changed trip, never one query per recipient.
                var allowed = sharing.findAllowedSubscriberIds(trip, users);
                for (var c : subscribers) {
                    if (allowed.contains(c.user)) queueNotification(c, CHANGED);
                    else closeConnection(c, CloseStatus.POLICY_VIOLATION);
                }
            } catch (Exception unavailable) {
                // A failed permission check never broadcasts; reconnect performs a fresh authorized read.
                subscribers.forEach(c -> closeConnection(c, CloseStatus.SERVER_ERROR));
            }
        }
    }

    @Scheduled(fixedDelay = 25_000)
    public void heartbeat() {
        var now = Instant.now();
        for (var c : connections.values()) {
            if (!c.expires.isAfter(now) || c.lastPong.isBefore(now.minusSeconds(75))) closeConnection(c, CloseStatus.POLICY_VIOLATION);
            else queueNotification(c, PING);
        }
    }

    private void queueNotification(Connection c, String payload) {
        if (!c.expires.isAfter(Instant.now())) { closeConnection(c, CloseStatus.POLICY_VIOLATION); return; }
        if (payload.equals(CHANGED)) c.pending.set(payload); else c.pending.compareAndSet(null, payload);
        sendPendingNotifications(c);
    }

    private void sendPendingNotifications(Connection c) {
        if (!c.sending.compareAndSet(false, true)) return;
        sends.execute(() -> {
            try {
                String message;
                while (c.socket.isOpen() && (message = c.pending.getAndSet(null)) != null) c.socket.sendMessage(new TextMessage(message));
            } catch (Exception failure) { closeConnection(c, CloseStatus.SERVER_ERROR);
            } finally {
                c.sending.set(false);
                if (c.socket.isOpen() && c.pending.get() != null) sendPendingNotifications(c);
            }
        });
    }

    private void closeConnection(Connection c, CloseStatus status) {
        connections.remove(c.socket.getId());
        sends.execute(() -> { try { c.socket.close(status); } catch (Exception ignored) {} });
    }

    @PreDestroy
    public void shutdown() {
        connections.values().forEach(c -> closeConnection(c, CloseStatus.GOING_AWAY));
        sends.close();
    }
}
