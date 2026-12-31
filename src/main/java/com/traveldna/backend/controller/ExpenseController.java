package com.traveldna.backend.controller;
import com.traveldna.backend.model.*;
import com.traveldna.backend.service.ExpenseService;
import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
@RestController
@RequestMapping("/api/trips/{tripId}/expenses")
@RequiredArgsConstructor
public class ExpenseController {
    private final ExpenseService service;
    @GetMapping ExpensePage list(@PathVariable UUID tripId,@PageableDefault(size=20) Pageable pageable) { return service.list(tripId,pageable); }
    @PostMapping @ResponseStatus(HttpStatus.CREATED)
    ExpenseResponse create(@PathVariable UUID tripId,@Valid @RequestBody ExpenseRequest request) { return service.create(tripId,request); }
    @PutMapping("/currency") @ResponseStatus(HttpStatus.NO_CONTENT)
    void currency(@PathVariable UUID tripId,@Valid @RequestBody ExpenseCurrencyRequest request) { service.currency(tripId,request); }
    @PutMapping("/{id}") ExpenseResponse update(@PathVariable UUID tripId,@PathVariable UUID id,@Valid @RequestBody ExpenseRequest request) { return service.update(tripId,id,request); }
    @DeleteMapping("/{id}") @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@PathVariable UUID tripId,@PathVariable UUID id) { service.delete(tripId,id); }
}
