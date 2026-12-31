package com.traveldna.backend.service;

import com.traveldna.backend.entity.ChecklistItem;
import com.traveldna.backend.model.ChecklistItemRequest;
import com.traveldna.backend.model.ChecklistItemResponse;
import com.traveldna.backend.model.ChecklistPage;
import com.traveldna.backend.model.TripChanged;
import com.traveldna.backend.repository.ChecklistRepository;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ChecklistService {
    private final ChecklistRepository repository;
    private final TripAccess access;
    private final ApplicationEventPublisher events;

    public ChecklistPage list(UUID tripId, Pageable pageable) {
        access.requireReadable(tripId);
        if (pageable.getOffset() > Integer.MAX_VALUE)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Checklist page offset is too large");
        var page = repository.findItems(tripId, PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(),
                Sort.by(Sort.Direction.DESC, "createdAt", "id")));
        return new ChecklistPage(page.getContent(), page.getNumber(), page.getSize(), page.hasNext(),
                page.getTotalElements(), page.getTotalPages());
    }

    @Transactional
    public ChecklistItemResponse create(UUID tripId, ChecklistItemRequest request) {
        access.requireEditableForUpdate(tripId);
        var item = repository.save(new ChecklistItem(tripId, request.text()));
        events.publishEvent(new TripChanged(tripId));
        return ChecklistItemResponse.from(item);
    }

    @Transactional
    public ChecklistItemResponse rename(UUID tripId, UUID id, ChecklistItemRequest request) {
        access.requireEditableForUpdate(tripId);
        var item = requireItem(tripId, id);
        if (!item.getText().equals(request.text())) {
            item.rename(request.text());
            events.publishEvent(new TripChanged(tripId));
        }
        return ChecklistItemResponse.from(item);
    }

    @Transactional
    public ChecklistItemResponse complete(UUID tripId, UUID id, boolean completed) {
        access.requireEditableForUpdate(tripId);
        var item = requireItem(tripId, id);
        if (item.isCompleted() != completed) {
            item.complete(completed);
            events.publishEvent(new TripChanged(tripId));
        }
        return ChecklistItemResponse.from(item);
    }

    @Transactional
    public void delete(UUID tripId, UUID id) {
        access.requireEditableForUpdate(tripId);
        repository.delete(requireItem(tripId, id));
        events.publishEvent(new TripChanged(tripId));
    }

    private ChecklistItem requireItem(UUID tripId, UUID id) {
        return repository.findByIdAndTripId(id, tripId).orElseThrow(
                () -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Checklist item not found"));
    }
}
