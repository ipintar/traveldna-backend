package com.traveldna.backend.model;
import java.math.BigDecimal;
public record ExpenseCategorySum(ExpenseCategory category, BigDecimal amount, long count) {}
