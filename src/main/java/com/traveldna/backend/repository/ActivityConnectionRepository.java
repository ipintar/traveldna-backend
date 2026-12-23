package com.traveldna.backend.repository;

import com.traveldna.backend.entity.ActivityConnection;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ActivityConnectionRepository extends JpaRepository<ActivityConnection, UUID> {}
