package com.traveldna.backend.trip;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

interface TripRepository extends JpaRepository<Trip, UUID> {}
