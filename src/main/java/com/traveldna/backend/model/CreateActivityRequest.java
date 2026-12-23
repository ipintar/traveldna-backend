package com.traveldna.backend.model;

import java.time.LocalDate;
import java.net.URI;
import com.fasterxml.jackson.annotation.JsonIgnore;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.AssertTrue;

public record CreateActivityRequest(
        @NotNull LocalDate date,
        @NotBlank @Size(max = 120) String name,
        @NotBlank @Pattern(regexp = "(?:[01][0-9]|2[0-3]):[0-5][0-9]") String startTime,
        @Size(max = 1000) String notes,
        @Valid PlaceLocation location,
        @Min(1) @Max(1440) Integer durationMinutes,
        ActivityCategory category,
        @Size(max = 2048) String link,
        @Valid IncomingActivityConnection incomingConnection) {
    public CreateActivityRequest {
        name = name == null ? null : name.strip();
        notes = notes == null || notes.isBlank() ? null : notes.strip();
        link = link == null || link.isBlank() ? null : link.strip();
    }

    @JsonIgnore
    @AssertTrue(message = "Link must be an HTTP or HTTPS URL without credentials or whitespace")
    public boolean isLinkValid() {
        if (link == null) return true;
        if (link.length() > 2048 || link.chars().anyMatch(c -> Character.isWhitespace(c) || Character.isSpaceChar(c) || Character.isISOControl(c))) return false;
        try {
            var uri = URI.create(link);
            return ("http".equalsIgnoreCase(uri.getScheme()) || "https".equalsIgnoreCase(uri.getScheme()))
                    && uri.getHost() != null && uri.getRawUserInfo() == null
                    && (uri.getPort() == -1 || uri.getPort() >= 1 && uri.getPort() <= 65535);
        } catch (IllegalArgumentException invalid) {
            return false;
        }
    }
}
