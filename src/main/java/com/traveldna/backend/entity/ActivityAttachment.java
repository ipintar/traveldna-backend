package com.traveldna.backend.entity;
import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
import lombok.*;
@Entity @Table(name="activity_attachments",schema="traveldna")
@Getter @NoArgsConstructor(access=AccessLevel.PROTECTED)
public class ActivityAttachment {
    @Id @GeneratedValue(strategy=GenerationType.UUID) private UUID id;
    @Column(name="trip_id",nullable=false) private UUID tripId;
    @Column(name="activity_id",nullable=false) private UUID activityId;
    @Column(nullable=false,length=120) private String filename;
    @Column(name="media_type",nullable=false,length=32) private String mediaType;
    @Column(name="byte_size",nullable=false) private long byteSize;
    @Column(name="created_at",nullable=false) private Instant createdAt;
    public ActivityAttachment(UUID tripId,UUID activityId,String filename,String mediaType,long byteSize) {
        this.tripId=tripId; this.activityId=activityId; this.filename=filename; this.mediaType=mediaType;
        this.byteSize=byteSize; this.createdAt=Instant.now();
    }
}
