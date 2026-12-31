package com.traveldna.backend.repository;
import com.traveldna.backend.entity.ActivityAttachment;
import com.traveldna.backend.model.AttachmentResponse;
import com.traveldna.backend.model.AttachmentUsage;
import java.util.*;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
public interface AttachmentRepository extends JpaRepository<ActivityAttachment,UUID> {
    @Query("select a.id,a.filename,a.mediaType,a.byteSize,a.createdAt from ActivityAttachment a where a.tripId=:trip and a.activityId=:activity order by a.createdAt,a.id")
    List<AttachmentResponse> items(@Param("trip") UUID trip,@Param("activity") UUID activity,Pageable pageable);
    @Query("select count(a),coalesce(sum(a.byteSize),0L) from ActivityAttachment a where a.tripId=:trip")
    AttachmentUsage usage(@Param("trip") UUID trip);
    Optional<ActivityAttachment> findByIdAndTripIdAndActivityId(UUID id,UUID tripId,UUID activityId);
}
