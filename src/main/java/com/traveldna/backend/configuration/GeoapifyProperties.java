package com.traveldna.backend.configuration;

import java.net.URI;
import java.time.Duration;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties("geoapify")
public record GeoapifyProperties(String apiKey, @NotNull URI baseUrl, @NotNull Duration connectTimeout,
        @NotNull Duration requestTimeout, @Min(1) @Max(5) int requestsPerSecond, @Min(1) int dailyLimit) {
    @Override public String toString() { return "GeoapifyProperties[apiKey=REDACTED]"; }
}
