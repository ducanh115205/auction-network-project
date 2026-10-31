package com.javaweb;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest(properties = {
        "tcp.server.port=0",
        "server.port=0",
        "spring.datasource.url=jdbc:h2:mem:ltm;MODE=MySQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "jwt.signerKey=test-only-jwt-secret-at-least-32-bytes-long",
        "jwt.issuer=online-auction-test",
        "jwt.expirationMinutes=5"
})
class DemoApplicationTests {
    @Test
    void contextLoads() {
    }
}
