package com.traveldna.backend.model;
import com.traveldna.backend.entity.ActivityAttachment;
import java.time.Instant;
import java.util.UUID;
public record AttachmentResponse(UUID id,String filename,String mediaType,long byteSize,Instant createdAt) {
    public static AttachmentResponse from(ActivityAttachment a) { return new AttachmentResponse(a.getId(),a.getFilename(),a.getMediaType(),a.getByteSize(),a.getCreatedAt()); }
}
