package com.traveldna.backend.repository;

import com.traveldna.backend.entity.TripActivity;
import com.traveldna.backend.model.ActivityMapPoint;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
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

    Slice<TripActivity> findByTripId(UUID tripId, Pageable pageable);

    boolean existsByTripIdAndDateBefore(UUID tripId, LocalDate date);
    boolean existsByTripIdAndDateAfter(UUID tripId, LocalDate date);
    boolean existsByIdAndTripId(UUID id, UUID tripId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<TripActivity> findByIdAndTripId(UUID id, UUID tripId);

    Optional<TripActivity> findOneByIdAndTripId(UUID id, UUID tripId);

    Slice<TripActivity> findByTripIdAndDate(UUID tripId, LocalDate date, Pageable pageable);

    // Read only marker fields, independently of timeline pagination and without a count query.
    @Query("""
            select a.id, a.name, a.startTime, a.durationMinutes, a.placeName, a.placeAddress,
                a.placeLatitude, a.placeLongitude, c.targetId, c.mode
            from TripActivity a left join ActivityConnection c on c.sourceId = a.id
            where a.tripId = :tripId and a.date = :date and a.placeId is not null
            """)
    Slice<ActivityMapPoint> findMapPoints(
            @Param("tripId") UUID tripId, @Param("date") LocalDate date, Pageable pageable);

    @Query("""
            select a.id from TripActivity a
            where a.tripId = :tripId and a.date = :date and a.placeId is not null
              and (a.startTime > :time or (a.startTime = :time and a.id > :id))
            order by a.startTime, a.id
            """)
    List<UUID> findFollowingLocatedActivity(@Param("tripId") UUID tripId, @Param("date") LocalDate date,
            @Param("time") LocalTime time, @Param("id") UUID id, Pageable pageable);

    boolean existsByTripIdAndDateAndStartTimeAndPlaceIdIsNotNull(UUID tripId, LocalDate date, LocalTime startTime);

    @Query("""
            select a.id, a.name, a.startTime, a.durationMinutes, a.placeName, a.placeAddress,
                a.placeLatitude, a.placeLongitude, c.targetId, c.mode
            from TripActivity a left join ActivityConnection c on c.sourceId = a.id
            where a.tripId = :tripId and a.date = :date and a.placeId is not null
              and (:excludeId is null or a.id <> :excludeId)
              and (a.startTime < :time or (a.startTime = :time and a.id < :excludeId))
            order by a.startTime desc, a.id desc
            """)
    List<ActivityMapPoint> findPreviousLocatedActivity(@Param("tripId") UUID tripId, @Param("date") LocalDate date,
            @Param("time") LocalTime time, @Param("excludeId") UUID excludeId, Pageable pageable);

    // The date bound uses the existing trip/day index; durations cannot exceed one day.
    @Query(value = """
            select a.* from traveldna.activities a
            where a.trip_id = :tripId and a.activity_date between :firstDate and :lastDate
              and a.duration_minutes is not null
              and (cast(:excludeId as uuid) is null or a.id <> cast(:excludeId as uuid))
              and a.activity_date + a.start_time < :endTime
              and a.activity_date + a.start_time + a.duration_minutes * interval '1 minute' > :startTime
            order by a.activity_date, a.start_time, a.id
            limit 6
            """, nativeQuery = true)
    List<TripActivity> findOverlaps(@Param("tripId") UUID tripId, @Param("firstDate") LocalDate firstDate,
            @Param("lastDate") LocalDate lastDate, @Param("startTime") LocalDateTime startTime,
            @Param("endTime") LocalDateTime endTime, @Param("excludeId") UUID excludeId);
}
