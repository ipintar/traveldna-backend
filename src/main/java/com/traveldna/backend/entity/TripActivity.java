package com.traveldna.backend.entity;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Entity
@Table(name = "activities", schema = "traveldna")
public class TripActivity {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "trip_id", nullable = false)
    private UUID tripId;

    @Column(name = "activity_date", nullable = false)
    private LocalDate date;

    @Column(nullable = false, length = 120)
    private String name;

    @Column(name = "start_time", nullable = false)
    private LocalTime startTime;

    @Column(length = 1000)
    private String notes;

    public TripActivity(UUID tripId, LocalDate date, String name, LocalTime startTime, String notes) {
        this.tripId = tripId;
        this.date = date;
        this.name = name;
        this.startTime = startTime;
        this.notes = notes;
    }

    public void update(LocalDate date, String name, LocalTime startTime, String notes) {
        this.date = date;
        this.name = name;
        this.startTime = startTime;
        this.notes = notes;
    }
}
