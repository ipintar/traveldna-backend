package com.traveldna.backend.model;
import java.util.List;
public record ExpensePage(List<ExpenseResponse> items, int page, int size, boolean hasNext, long totalElements,
        int totalPages, String currency, int fractionDigits, String total, List<ExpenseCategoryTotal> categories) {}
