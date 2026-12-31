package com.traveldna.backend.model;
import jakarta.validation.constraints.*;
import java.util.Locale;
public record ExpenseCurrencyRequest(@NotBlank @Pattern(regexp="[A-Z]{3}") String currency) {
    public ExpenseCurrencyRequest { currency = currency == null ? null : currency.strip().toUpperCase(Locale.ROOT); }
}
