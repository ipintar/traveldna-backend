package com.traveldna.backend.repository;

import com.traveldna.backend.entity.TripActivity;

import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ActivityRepository extends JpaRepository<TripActivity, UUID> {
    @Modifying(flushAutomatically = true)
    @Query("delete from TripActivity a where a.tripId = :tripId")
    int deleteAllForTrip(@Param("tripId") UUID tripId);

    boolean existsByTripIdAndDateBefore(UUID tripId, LocalDate date);
    boolean existsByTripIdAndDateAfter(UUID tripId, LocalDate date);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<TripActivity> findByIdAndTripId(UUID id, UUID tripId);

    Optional<TripActivity> findOneByIdAndTripId(UUID id, UUID tripId);

    Slice<TripActivity> findByTripIdAndDate(UUID tripId, LocalDate date, Pageable pageable);
}
