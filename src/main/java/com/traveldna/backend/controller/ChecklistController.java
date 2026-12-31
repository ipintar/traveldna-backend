package com.traveldna.backend.controller;

import com.traveldna.backend.model.ChecklistCompletionRequest;
import com.traveldna.backend.model.ChecklistItemRequest;
import com.traveldna.backend.model.ChecklistItemResponse;
import com.traveldna.backend.model.ChecklistPage;
import com.traveldna.backend.service.ChecklistService;
import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/trips/{tripId}/checklist")
@RequiredArgsConstructor
public class ChecklistController {
    private final ChecklistService service;

    @GetMapping
    ChecklistPage list(@PathVariable UUID tripId, @PageableDefault(size = 20) Pageable pageable) {
        return service.list(tripId, pageable);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    ChecklistItemResponse create(@PathVariable UUID tripId, @Valid @RequestBody ChecklistItemRequest request) {
        return service.create(tripId, request);
    }

    @PutMapping("/{id}")
    ChecklistItemResponse rename(@PathVariable UUID tripId, @PathVariable UUID id, @Valid @RequestBody ChecklistItemRequest request) {
        return service.rename(tripId, id, request);
    }

    @PutMapping("/{id}/completion")
    ChecklistItemResponse complete(@PathVariable UUID tripId, @PathVariable UUID id, @Valid @RequestBody ChecklistCompletionRequest request) {
        return service.complete(tripId, id, request.completed());
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@PathVariable UUID tripId, @PathVariable UUID id) { service.delete(tripId, id); }
}
