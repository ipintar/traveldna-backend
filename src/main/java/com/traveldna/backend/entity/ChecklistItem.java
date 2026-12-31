package com.traveldna.backend.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "checklist_items", schema = "traveldna")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ChecklistItem {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;
    @Column(name = "trip_id", nullable = false)
    private UUID tripId;
    @Column(nullable = false, length = 200)
    private String text;
    @Column(nullable = false)
    private boolean completed;
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    public ChecklistItem(UUID tripId, String text) {
        this.tripId = tripId;
        this.text = text;
        this.createdAt = Instant.now();
    }

    public void rename(String text) { this.text = text; }
    public void complete(boolean completed) { this.completed = completed; }
}
