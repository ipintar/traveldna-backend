package com.traveldna.backend.repository;

import com.traveldna.backend.model.TripMemberResponse;
import com.traveldna.backend.model.TripRole;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class TripSharingRepository {
    private final JdbcClient jdbc;

    public record Invitation(UUID tripId, Instant expiresAt) {}

    public Optional<Invitation> findInvitation(String hash) {
        return jdbc.sql("select trip_id, expires_at from traveldna.trip_invitations where token_hash = :hash")
                .param("hash", hash).query((row, index) -> new Invitation(row.getObject("trip_id", UUID.class),
                        row.getObject("expires_at", OffsetDateTime.class).toInstant())).optional();
    }

    public void replaceInvitation(UUID tripId, String hash, Instant expiresAt) {
        jdbc.sql("""
                insert into traveldna.trip_invitations (trip_id, token_hash, expires_at)
                values (:id, :hash, :expiry)
                on conflict (trip_id) do update set token_hash = excluded.token_hash,
                    expires_at = excluded.expires_at
                """).param("id", tripId).param("hash", hash)
                .param("expiry", OffsetDateTime.ofInstant(expiresAt, ZoneOffset.UTC)).update();
        jdbc.sql("delete from traveldna.trip_member_blocks where trip_id = :id").param("id", tripId).update();
    }

    public void accept(UUID tripId, UUID userId, String displayName) {
        jdbc.sql("insert into traveldna.trip_members (trip_id, user_id, display_name) values (:trip, :user, :name) on conflict do nothing")
                .param("trip", tripId).param("user", userId).param("name", displayName).update();
    }

    public boolean isMember(UUID tripId, UUID userId) {
        return jdbc.sql("select exists(select 1 from traveldna.trip_members where trip_id = :trip and user_id = :user)")
                .param("trip", tripId).param("user", userId).query(Boolean.class).single();
    }

    public boolean isBlocked(UUID tripId, UUID userId) {
        return jdbc.sql("select exists(select 1 from traveldna.trip_member_blocks where trip_id = :trip and user_id = :user)")
                .param("trip", tripId).param("user", userId).query(Boolean.class).single();
    }

    public Set<UUID> findAllowedSubscriberIds(UUID tripId, Collection<UUID> userIds) {
        if (userIds.isEmpty()) return Set.of();
        return Set.copyOf(jdbc.sql("""
                select owner_id from traveldna.trips where id = :trip and owner_id in (:users)
                union select user_id from traveldna.trip_members where trip_id = :trip and user_id in (:users)
                """).param("trip", tripId).param("users", userIds).query(UUID.class).list());
    }

    public List<TripMemberResponse> members(UUID tripId, UUID currentUser, int limit, long offset) {
        return jdbc.sql("""
                select user_id, display_name, role from traveldna.trip_members where trip_id = :trip
                order by joined_at, user_id limit :limit offset :offset
                """).param("trip", tripId).param("limit", limit).param("offset", offset)
                .query((row, index) -> {
                    var id = row.getObject("user_id", UUID.class);
                    return new TripMemberResponse(id, row.getString("display_name"), TripRole.valueOf(row.getString("role")), id.equals(currentUser));
                }).list();
    }

    public long memberCount(UUID tripId) {
        return jdbc.sql("select count(*) from traveldna.trip_members where trip_id = :trip")
                .param("trip", tripId).query(Long.class).single();
    }

    public Optional<TripMemberResponse> member(UUID tripId, UUID userId) {
        return jdbc.sql("select display_name, role from traveldna.trip_members where trip_id = :trip and user_id = :user")
                .param("trip", tripId).param("user", userId)
                .query((row, index) -> new TripMemberResponse(userId, row.getString("display_name"), TripRole.valueOf(row.getString("role")), true)).optional();
    }

    public void removeMember(UUID tripId, UUID userId, boolean block) {
        jdbc.sql("delete from traveldna.trip_members where trip_id = :trip and user_id = :user")
                .param("trip", tripId).param("user", userId).update();
        if (block) jdbc.sql("insert into traveldna.trip_member_blocks (trip_id, user_id) values (:trip, :user) on conflict do nothing")
                .param("trip", tripId).param("user", userId).update();
    }

    public void rename(UUID tripId, UUID userId, String name) {
        jdbc.sql("update traveldna.trip_members set display_name = :name where trip_id = :trip and user_id = :user")
                .param("trip", tripId).param("user", userId).param("name", name).update();
    }

    public Map<UUID, TripRole> roles(Collection<UUID> tripIds, UUID userId) {
        if (tripIds.isEmpty()) return Map.of();
        return jdbc.sql("select trip_id, role from traveldna.trip_members where user_id = :user and trip_id in (:trips)")
                .param("user", userId).param("trips", tripIds)
                .query((row, index) -> Map.entry(row.getObject("trip_id", UUID.class), TripRole.valueOf(row.getString("role"))))
                .list().stream().collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
    }

    public void updateRole(UUID tripId, UUID userId, TripRole role) {
        jdbc.sql("update traveldna.trip_members set role = :role where trip_id = :trip and user_id = :user")
                .param("role", role.name()).param("trip", tripId).param("user", userId).update();
    }

    public void stopSharing(UUID tripId) {
        jdbc.sql("delete from traveldna.trip_invitations where trip_id = :id").param("id", tripId).update();
        jdbc.sql("delete from traveldna.trip_members where trip_id = :id").param("id", tripId).update();
        jdbc.sql("delete from traveldna.trip_member_blocks where trip_id = :id").param("id", tripId).update();
    }
}
