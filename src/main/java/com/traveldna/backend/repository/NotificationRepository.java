package com.traveldna.backend.repository;

import com.traveldna.backend.model.NotificationResponse;
import java.time.LocalDate;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class NotificationRepository {
    private final JdbcClient jdbc;
    private static final String VISIBLE = """
            from traveldna.notification_recipients r
            join traveldna.notifications n on n.id = r.notification_id
            join traveldna.trips t on t.id = n.trip_id
            where r.user_id = :user and not r.dismissed
              and (t.owner_id = :user or exists (select 1 from traveldna.trip_members m
                  where m.trip_id = t.id and m.user_id = :user))
            """;
    private static final String ITEM = """
            select n.id, n.trip_id, t.name as trip_name, a.id as activity_id,
                greatest(t.start_date, least(coalesce(a.activity_date, n.target_date, t.start_date), t.end_date)) as target_date,
                n.title, n.message, n.created_at, r.read_at is not null as is_read
            from traveldna.notification_recipients r
            join traveldna.notifications n on n.id = r.notification_id
            join traveldna.trips t on t.id = n.trip_id
            left join traveldna.activities a on a.id = n.activity_id and a.trip_id = n.trip_id
            where r.user_id = :user and not r.dismissed
              and (t.owner_id = :user or exists (select 1 from traveldna.trip_members m
                  where m.trip_id = t.id and m.user_id = :user))
            """;
    private static final RowMapper<NotificationResponse> ITEM_MAPPER = (row, index) -> new NotificationResponse(
            row.getLong("id"), row.getObject("trip_id", UUID.class), row.getString("trip_name"),
            row.getObject("activity_id", UUID.class), row.getObject("target_date", LocalDate.class),
            row.getString("title"), row.getString("message"), row.getObject("created_at", OffsetDateTime.class).toInstant(),
            row.getBoolean("is_read"));

    public Optional<Long> insert(UUID trip, UUID actor, UUID activity, LocalDate date, String title, String message) {
        return jdbc.sql("""
                insert into traveldna.notifications(trip_id, activity_id, target_date, title, message)
                select :trip, :activity, :date, :title, :message
                where exists (select 1 from traveldna.trip_members where trip_id = :trip and user_id <> :actor)
                   or exists (select 1 from traveldna.trips where id = :trip and owner_id <> :actor)
                returning id
                """).param("trip", trip).param("actor", actor).param("activity", activity).param("date", date)
                .param("title", title).param("message", message).query(Long.class).optional();
    }

    public void addRecipients(long id, UUID trip, UUID actor) {
        // One database-side batch, without loading the complete group into application memory.
        jdbc.sql("""
                insert into traveldna.notification_recipients(notification_id, user_id)
                select :id, user_id from traveldna.trip_members where trip_id = :trip and user_id <> :actor
                union select :id, owner_id from traveldna.trips where id = :trip and owner_id <> :actor
                """).param("id", id).param("trip", trip).param("actor", actor).update();
    }

    public record Counts(long total, long unread) {}

    public Counts counts(UUID user, boolean unreadOnly) {
        if (unreadOnly) {
            long unread = unreadCount(user);
            return new Counts(unread, unread);
        }
        return jdbc.sql("select count(*) as total, count(*) filter (where r.read_at is null) as unread " + VISIBLE)
                .param("user", user).query((row, index) -> new Counts(row.getLong("total"), row.getLong("unread"))).single();
    }

    public long unreadCount(UUID user) {
        return jdbc.sql("select count(*) " + VISIBLE + " and r.read_at is null")
                .param("user", user).query(Long.class).single();
    }

    public List<NotificationResponse> page(UUID user, int limit, long offset, boolean unreadOnly) {
        return jdbc.sql(ITEM + (unreadOnly ? " and r.read_at is null" : "") + " order by n.id desc limit :limit offset :offset")
                .param("user", user).param("limit", limit).param("offset", offset).query(ITEM_MAPPER).list();
    }

    public Optional<NotificationResponse> findVisible(long id, UUID user) {
        return jdbc.sql(ITEM + " and n.id = :id").param("id", id).param("user", user).query(ITEM_MAPPER).optional();
    }

    public boolean lockReceipt(long id, UUID user) {
        return jdbc.sql("""
                select r.notification_id from traveldna.notification_recipients r
                join traveldna.notifications n on n.id = r.notification_id
                join traveldna.trips t on t.id = n.trip_id
                where r.notification_id = :id and r.user_id = :user
                  and (t.owner_id = :user or exists (select 1 from traveldna.trip_members m
                      where m.trip_id = t.id and m.user_id = :user)) for update of r
                """).param("id", id).param("user", user).query(Long.class).optional().isPresent();
    }

    public void markRead(long id, UUID user) {
        jdbc.sql("update traveldna.notification_recipients set read_at = coalesce(read_at, statement_timestamp()) where notification_id = :id and user_id = :user")
                .param("id", id).param("user", user).update();
    }

    public void dismiss(long id, UUID user) {
        jdbc.sql("update traveldna.notification_recipients set dismissed = true, dismissed_at = coalesce(dismissed_at, statement_timestamp()) where notification_id = :id and user_id = :user")
                .param("id", id).param("user", user).update();
    }

    public record RemovedReceipt(long notificationId, UUID userId) {}

    public List<RemovedReceipt> deleteReadBefore(Instant cutoff, int limit) {
        return jdbc.sql("""
                with expired as (
                    select notification_id, user_id from traveldna.notification_recipients
                    where not dismissed and read_at <= :cutoff
                    order by read_at, notification_id, user_id limit :limit for update skip locked
                )
                delete from traveldna.notification_recipients r using expired e
                where r.notification_id = e.notification_id and r.user_id = e.user_id
                returning r.notification_id, r.user_id
                """).param("cutoff", OffsetDateTime.ofInstant(cutoff, ZoneOffset.UTC)).param("limit", limit)
                .query((row, index) -> new RemovedReceipt(row.getLong("notification_id"), row.getObject("user_id", UUID.class))).list();
    }

    public List<RemovedReceipt> deleteDismissedBefore(Instant cutoff, int limit) {
        return jdbc.sql("""
                with expired as (
                    select notification_id, user_id from traveldna.notification_recipients
                    where dismissed and dismissed_at <= :cutoff
                    order by dismissed_at, notification_id, user_id limit :limit for update skip locked
                )
                delete from traveldna.notification_recipients r using expired e
                where r.notification_id = e.notification_id and r.user_id = e.user_id
                returning r.notification_id, r.user_id
                """).param("cutoff", OffsetDateTime.ofInstant(cutoff, ZoneOffset.UTC)).param("limit", limit)
                .query((row, index) -> new RemovedReceipt(row.getLong("notification_id"), row.getObject("user_id", UUID.class))).list();
    }

    public int deleteUnreferencedNotifications(Collection<Long> candidates) {
        if (candidates.isEmpty()) return 0;
        // Check only this batch's event IDs, never scan the complete notification history.
        return jdbc.sql("""
                with orphaned as (
                    select n.id from traveldna.notifications n where n.id in (:ids)
                      and not exists (select 1 from traveldna.notification_recipients r where r.notification_id = n.id)
                    for update skip locked
                )
                delete from traveldna.notifications n using orphaned o where n.id = o.id
                """).param("ids", candidates).update();
    }

    public Set<UUID> findLiveRecipients(long id, Collection<UUID> users) {
        if (users.isEmpty()) return Set.of();
        return Set.copyOf(jdbc.sql("""
                select r.user_id from traveldna.notification_recipients r
                join traveldna.notifications n on n.id = r.notification_id
                join traveldna.trips t on t.id = n.trip_id
                where n.id = :id and r.user_id in (:users) and not r.dismissed
                  and (t.owner_id = r.user_id or exists (select 1 from traveldna.trip_members m
                      where m.trip_id = t.id and m.user_id = r.user_id))
                """).param("id", id).param("users", users).query(UUID.class).list());
    }
}
