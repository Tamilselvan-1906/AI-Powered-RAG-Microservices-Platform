package com.example.AI_microservices.config;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JwtUtilTest {

    private static final String SECRET = "unit-test-secret-key-with-at-least-32-bytes!!";

    @Test
    void generatedTokenRoundTrips() {
        JwtUtil jwtUtil = new JwtUtil(SECRET, 60_000, false);
        String token = jwtUtil.generateToken("alice");

        assertThat(jwtUtil.extractUsername(token)).isEqualTo("alice");
        assertThat(jwtUtil.isTokenValid(token, "alice")).isTrue();
        assertThat(jwtUtil.isTokenValid(token, "bob")).isFalse();
    }

    @Test
    void rejectsShortSecret() {
        assertThatThrownBy(() -> new JwtUtil("too-short", 60_000, false))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("at least 32 bytes");
    }

    @Test
    void rejectsMissingSecretWhenEphemeralIsDisabled() {
        assertThatThrownBy(() -> new JwtUtil("", 60_000, false))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("JWT_SECRET");
    }

    @Test
    void generatedEphemeralSecretStillWorks() {
        JwtUtil jwtUtil = new JwtUtil("", 60_000, true);
        String token = jwtUtil.generateToken("bob");
        assertThat(jwtUtil.extractUsername(token)).isEqualTo("bob");
    }

    @Test
    void rejectsTamperedToken() {
        JwtUtil jwtUtil = new JwtUtil(SECRET, 60_000, false);
        String token = jwtUtil.generateToken("alice");
        String tampered = token.substring(0, token.length() - 2) + "xx";

        assertThat(jwtUtil.isTokenValid(tampered, "alice")).isFalse();
    }
}
