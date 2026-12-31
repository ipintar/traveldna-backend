package com.traveldna.backend.model;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
public record ExpenseRequest(@NotBlank @Size(max=120) @Pattern(regexp="[^\\p{Cntrl}]*") String name,
        @NotNull @DecimalMin(value="0", inclusive=false) @Digits(integer=12, fraction=3) BigDecimal amount,
        @NotNull ExpenseCategory category, @NotBlank @Pattern(regexp="[A-Z]{3}") String currency) {
    public ExpenseRequest { name = name == null ? null : name.strip(); }
}
