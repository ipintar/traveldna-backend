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

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from Trip t where t.id = :id and t.ownerId = :ownerId")
    Optional<Trip> findOwnedForUpdate(@Param("id") UUID id, @Param("ownerId") UUID ownerId);
    // Trip date changes and activity writes must validate against the same locked range.
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from Trip t where t.id = :id")
    Optional<Trip> findForUpdate(@Param("id") UUID id);
}
