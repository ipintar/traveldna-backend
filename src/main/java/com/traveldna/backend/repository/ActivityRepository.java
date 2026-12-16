package com.traveldna.backend.repository;

import com.traveldna.backend.entity.TripActivity;

import java.time.LocalDate;
import java.util.UUID;

import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ActivityRepository extends JpaRepository<TripActivity, UUID> {
    Slice<TripActivity> findByTripIdAndDate(UUID tripId, LocalDate date, Pageable pageable);
}
