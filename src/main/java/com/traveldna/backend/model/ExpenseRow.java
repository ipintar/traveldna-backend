package com.traveldna.backend.model;
import java.math.BigDecimal;
import java.util.UUID;
public record ExpenseRow(UUID id, String name, BigDecimal amount, ExpenseCategory category) {}
