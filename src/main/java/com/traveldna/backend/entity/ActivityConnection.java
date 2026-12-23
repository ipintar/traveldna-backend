package com.traveldna.backend.entity;

import com.traveldna.backend.model.TransportMode;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Entity
@Table(name = "activity_connections", schema = "traveldna")
public class ActivityConnection {
    @Id
    @Column(name = "source_id")
    private UUID sourceId;

    @Column(name = "target_id", nullable = false)
    private UUID targetId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private TransportMode mode;

    public ActivityConnection(UUID sourceId, UUID targetId, TransportMode mode) {
        this.sourceId = sourceId;
        update(targetId, mode);
    }

    public void update(UUID targetId, TransportMode mode) {
        this.targetId = targetId;
        this.mode = mode;
    }
}
