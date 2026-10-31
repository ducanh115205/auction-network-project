package com.javaweb.security;

import static org.assertj.core.api.Assertions.assertThat;

import com.javaweb.entity.User;
import com.javaweb.enums.UserRole;
import com.javaweb.enums.UserStatus;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;

class JwtProviderTest {
    private static final String SECRET = "test-only-jwt-secret-at-least-32-bytes-long";
    private static final String ISSUER = "online-auction-test";

    private final JwtProvider jwtProvider = new JwtProvider(SECRET, ISSUER, 5);

    @Test
    void generatedTokenContainsExpectedClaimsAndIsValid() {
        User user = new User();
        user.setId(7L);
        user.setUsername("alice");
        user.setRole(UserRole.user);
        user.setStatus(UserStatus.active);

        String token = jwtProvider.generateToken(user);
        Jwt decoded = jwtProvider.getJwtDecoder().decode(token);

        assertThat(jwtProvider.isTokenValid(token)).isTrue();
        assertThat(jwtProvider.extractUsername(token)).isEqualTo("alice");
        assertThat(decoded.getClaimAsString("iss")).isEqualTo(ISSUER);
        assertThat(decoded.<Number>getClaim("userId").longValue()).isEqualTo(7L);
        assertThat(decoded.getClaimAsStringList("roles")).containsExactly("ROLE_USER");
        assertThat(decoded.getExpiresAt()).isAfter(decoded.getIssuedAt());
    }

    @Test
    void tamperedTokenIsInvalid() {
        assertThat(jwtProvider.isTokenValid("not-a-valid-jwt")).isFalse();
    }
}
