package com.traveldna.backend.repository;

import com.traveldna.backend.entity.Trip;

import java.util.Optional;
import java.util.UUID;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.repository.query.Param;

public interface TripRepository extends JpaRepository<Trip, UUID> {
    Optional<Trip> findByIdAndOwnerId(UUID id, UUID ownerId);

    Page<Trip> findByOwnerId(UUID ownerId, Pageable pageable);

    @Query(value = """
            select exists(select 1 from traveldna.trips t
                where t.id = :id and (t.owner_id = :userId or exists (
                    select 1 from traveldna.trip_members m where m.trip_id = t.id and m.user_id = :userId)))
            """, nativeQuery = true)
    boolean existsReadable(@Param("id") UUID id, @Param("userId") UUID userId);

    @Query(value = """
            select t.* from traveldna.trips t
            where t.id = :id and (t.owner_id = :userId or exists (
                select 1 from traveldna.trip_members m where m.trip_id = t.id and m.user_id = :userId))
            """, nativeQuery = true)
    Optional<Trip> findReadable(@Param("id") UUID id, @Param("userId") UUID userId);

    @Query(value = """
            select t.* from traveldna.trips t join traveldna.trip_members m on m.trip_id = t.id
            where m.user_id = :userId and t.owner_id <> :userId order by t.start_date, t.name, t.id
            """, countQuery = """
            select count(*) from traveldna.trips t join traveldna.trip_members m on m.trip_id = t.id
            where m.user_id = :userId and t.owner_id <> :userId
            """, nativeQuery = true)
    Page<Trip> findShared(@Param("userId") UUID userId, Pageable pageable);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from Trip t where t.id = :id and t.ownerId = :ownerId")
    Optional<Trip> findOwnedForUpdate(@Param("id") UUID id, @Param("ownerId") UUID ownerId);
    // Membership changes and plan writes share this parent lock.
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from Trip t where t.id = :id")
    Optional<Trip> findForUpdate(@Param("id") UUID id);
}
