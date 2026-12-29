package com.traveldna.backend.configuration;

import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.BadJwtException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SecurityConfigurationTest {
    @Test
    void missingProjectConfigurationFailsClosed() {
        var decoder = new SecurityConfiguration().jwtDecoder("");
        assertThatThrownBy(() -> decoder.decode("any-token")).isInstanceOf(BadJwtException.class);
    }

    @Test
    void rejectsInsecureOrUnrelatedIssuerEndpoints() {
        for (var url : new String[]{"http://project.supabase.co", "https://unrelated.example", "https://project.supabase.co/other"}) {
            assertThatThrownBy(() -> new SecurityConfiguration().jwtDecoder(url)).isInstanceOf(IllegalArgumentException.class);
        }
    }
}
