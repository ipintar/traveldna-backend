package com.traveldna.backend.repository;

import com.traveldna.backend.entity.ChecklistItem;
import com.traveldna.backend.model.ChecklistItemResponse;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ChecklistRepository extends JpaRepository<ChecklistItem, UUID> {
    @Query("select i.id, i.text, i.completed from ChecklistItem i where i.tripId = :tripId")
    Page<ChecklistItemResponse> findItems(@Param("tripId") UUID tripId, Pageable pageable);

    Optional<ChecklistItem> findByIdAndTripId(UUID id, UUID tripId);
}
