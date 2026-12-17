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

public interface ActivityRepository extends JpaRepository<TripActivity, UUID> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<TripActivity> findByIdAndTripId(UUID id, UUID tripId);

    Slice<TripActivity> findByTripIdAndDate(UUID tripId, LocalDate date, Pageable pageable);
}
