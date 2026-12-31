package com.traveldna.backend.controller;
import com.traveldna.backend.model.TripSnapshot;
import com.traveldna.backend.service.TripSnapshotService;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
@RestController
@RequiredArgsConstructor
public class TripSnapshotController {
    private final TripSnapshotService service;
    @GetMapping("/api/trips/{id}/snapshot")
    TripSnapshot snapshot(@PathVariable UUID id) { return service.snapshot(id); }
}
