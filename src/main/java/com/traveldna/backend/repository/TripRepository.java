package com.traveldna.backend.repository;

import com.traveldna.backend.entity.Trip;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface TripRepository extends JpaRepository<Trip, UUID> {}
