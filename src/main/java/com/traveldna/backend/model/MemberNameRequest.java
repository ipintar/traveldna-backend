package com.traveldna.backend.model;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record MemberNameRequest(@NotBlank @Size(max = 80) @Pattern(regexp = "[^\\p{Cntrl}]*") String displayName) {
    public MemberNameRequest { displayName = displayName == null ? null : displayName.strip(); }
}
