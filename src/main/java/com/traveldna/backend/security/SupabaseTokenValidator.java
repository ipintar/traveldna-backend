package com.traveldna.backend.security;

import java.util.UUID;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtValidators;

public final class SupabaseTokenValidator {
    private SupabaseTokenValidator() {}

    public static OAuth2TokenValidator<Jwt> forIssuer(String issuer) {
        return new DelegatingOAuth2TokenValidator<>(JwtValidators.createDefaultWithIssuer(issuer), jwt -> {
            try {
                var id = UUID.fromString(jwt.getSubject());
                if (!id.toString().equals(jwt.getSubject()) || jwt.getExpiresAt() == null || jwt.getIssuedAt() == null
                        || !jwt.getAudience().contains("authenticated") || !"authenticated".equals(jwt.getClaimAsString("role"))
                        || Boolean.TRUE.equals(jwt.getClaimAsBoolean("is_anonymous"))) throw new IllegalArgumentException();
                return OAuth2TokenValidatorResult.success();
            } catch (RuntimeException invalid) {
                return OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token", "Invalid user token", null));
            }
        });
    }
}
