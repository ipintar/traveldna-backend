package com.traveldna.backend.repository;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class TripSharingRepository {
    private final JdbcClient jdbc;

    public record Invitation(UUID tripId, Instant expiresAt, UUID acceptedBy) {}

    public Optional<Invitation> findInvitation(String hash) {
        return jdbc.sql("select trip_id, expires_at, accepted_by from traveldna.trip_invitations where token_hash = :hash")
                .param("hash", hash).query((row, index) -> new Invitation(row.getObject("trip_id", UUID.class),
                        row.getObject("expires_at", OffsetDateTime.class).toInstant(), row.getObject("accepted_by", UUID.class))).optional();
    }

    public void replaceInvitation(UUID tripId, String hash, Instant expiresAt) {
        jdbc.sql("""
                insert into traveldna.trip_invitations (trip_id, token_hash, expires_at)
                values (:id, :hash, :expiry)
                on conflict (trip_id) do update set token_hash = excluded.token_hash,
                    expires_at = excluded.expires_at, accepted_by = null
                """).param("id", tripId).param("hash", hash)
                .param("expiry", OffsetDateTime.ofInstant(expiresAt, java.time.ZoneOffset.UTC)).update();
    }

    public void accept(UUID tripId, UUID userId) {
        jdbc.sql("insert into traveldna.trip_members (trip_id, user_id) values (:trip, :user) on conflict do nothing")
                .param("trip", tripId).param("user", userId).update();
        jdbc.sql("update traveldna.trip_invitations set accepted_by = :user where trip_id = :trip")
                .param("trip", tripId).param("user", userId).update();
    }

    public void stopSharing(UUID tripId) {
        jdbc.sql("delete from traveldna.trip_invitations where trip_id = :id").param("id", tripId).update();
        jdbc.sql("delete from traveldna.trip_members where trip_id = :id").param("id", tripId).update();
    }
}
