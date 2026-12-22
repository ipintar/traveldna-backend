package com.traveldna.backend.entity;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import com.traveldna.backend.model.ActivityCategory;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Enumerated;
import jakarta.persistence.EnumType;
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

    @Column(name = "duration_minutes")
    private Integer durationMinutes;

    @Enumerated(EnumType.STRING)
    @Column(length = 32)
    private ActivityCategory category;

    @Column(length = 2048)
    private String link;

    @Column(name = "place_id", length = 1024)
    private String placeId;
    @Column(name = "place_name", length = 200)
    private String placeName;
    @Column(name = "place_address", length = 500)
    private String placeAddress;
    @Column(name = "place_latitude", precision = 12, scale = 9)
    private BigDecimal placeLatitude;
    @Column(name = "place_longitude", precision = 12, scale = 9)
    private BigDecimal placeLongitude;

    public void setLocation(String placeId, String name, String address, BigDecimal latitude, BigDecimal longitude) {
        this.placeId = placeId;
        this.placeName = name;
        this.placeAddress = address;
        this.placeLatitude = latitude;
        this.placeLongitude = longitude;
    }

    public TripActivity(UUID tripId, LocalDate date, String name, LocalTime startTime, String notes,
            Integer durationMinutes, ActivityCategory category, String link) {
        this.tripId = tripId;
        this.date = date;
        this.name = name;
        this.startTime = startTime;
        this.notes = notes;
        this.durationMinutes = durationMinutes;
        this.category = category;
        this.link = link;
    }

    public void update(LocalDate date, String name, LocalTime startTime, String notes,
            Integer durationMinutes, ActivityCategory category, String link) {
        this.date = date;
        this.name = name;
        this.startTime = startTime;
        this.notes = notes;
        this.durationMinutes = durationMinutes;
        this.category = category;
        this.link = link;
    }
}
