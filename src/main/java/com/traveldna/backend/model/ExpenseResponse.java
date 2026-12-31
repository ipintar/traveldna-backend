package com.traveldna.backend.model;
import java.util.UUID;
public record ExpenseResponse(UUID id, String name, String amount, ExpenseCategory category) {}
