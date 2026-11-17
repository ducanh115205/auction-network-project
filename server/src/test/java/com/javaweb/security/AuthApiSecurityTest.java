package com.javaweb.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
    "spring.config.import=",
    "tcp.server.port=0",
    "spring.datasource.url=jdbc:h2:mem:auth-api-test;MODE=MySQL;DB_CLOSE_DELAY=-1",
    "spring.datasource.driver-class-name=org.h2.Driver",
    "spring.datasource.username=sa",
    "spring.datasource.password=",
    "spring.jpa.hibernate.ddl-auto=create-drop",
    "jwt.signerKey=auth-api-tests-only-key-at-least-32-bytes",
    "jwt.issuer=auth-api-test",
    "jwt.expirationMinutes=5"
})
class AuthApiSecurityTest {
    @Autowired TestRestTemplate http;

    @Test
    void anonymousRegistrationAndLoginWorkButUserCannotAccessAdminApi() {
        String username = "auth-" + UUID.randomUUID();
        // Test fixture only, stored in the isolated H2 test database.
        String password = "auth-test-fixture";
        var registered = http.postForEntity("/public/register", Map.of(
            "username", username, "fullname", "Auth Test", "password", password), String.class);
        assertThat(registered.getStatusCode()).isEqualTo(HttpStatus.OK);

        var loggedIn = http.postForEntity("/login", Map.of(
            "username", username, "password", password), String.class);
        assertThat(loggedIn.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(loggedIn.getBody()).isNotBlank();
        var headers = new HttpHeaders();
        headers.setBearerAuth(loggedIn.getBody());
        assertThat(http.exchange("/me/inventory", HttpMethod.GET,
            new HttpEntity<>(headers), String.class).getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(http.exchange("/admin/items", HttpMethod.POST,
            new HttpEntity<>(Map.of("name", "Test item", "quantity", 1), headers), String.class)
            .getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void registrationReachesValidationAndOtherRoutesStillRequireAuthentication() {
        assertThat(http.postForEntity("/public/register", Map.of(), String.class)
            .getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(http.getForEntity("/me/bids", String.class)
            .getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(http.postForEntity("/public/other", Map.of(), String.class)
            .getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }
}
