package com.traveldna.backend.model;

import java.math.BigDecimal;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record PlaceLocation(
        @NotBlank @Size(max = 1024) String placeId,
        @NotBlank @Size(max = 200) String name,
        @NotBlank @Size(max = 500) String address,
        @NotNull @DecimalMin("-90") @DecimalMax("90") BigDecimal latitude,
        @NotNull @DecimalMin("-180") @DecimalMax("180") BigDecimal longitude) {
    public PlaceLocation {
        placeId = placeId == null ? null : placeId.strip();
        name = name == null ? null : name.strip();
        address = address == null ? null : address.strip();
    }
}
