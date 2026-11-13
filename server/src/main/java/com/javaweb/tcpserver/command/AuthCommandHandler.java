package com.javaweb.tcpserver.command;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.javaweb.security.JwtProvider;
import com.javaweb.tcpserver.room.AuctionRoomManager;
import com.javaweb.tcpserver.session.ClientSession;
import java.math.BigDecimal;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class AuthCommandHandler {
    private final JwtProvider jwtProvider;
    private final ObjectMapper objectMapper;
    private final AuctionRoomManager roomManager;

    public JsonNode handle(ClientSession session, JsonNode payload) {
        // A failed AUTH must not leave a previously authenticated identity active.
        session.clearAuthentication();
        // AUTH lại cần JOIN lại, không giữ room của danh tính cũ khi token bị từ chối/đổi user.
        roomManager.leaveAll(session);

        JsonNode token = payload.path("token");
        if (!token.isTextual() || token.textValue().isBlank()) {
            throw new IllegalArgumentException("JWT token is required");
        }

        // This decoder verifies the signature, issuer and JWT timestamps.
        Jwt jwt = jwtProvider.getJwtDecoder().decode(token.textValue());
        Object userIdClaim = jwt.getClaims().get("userId");
        if (!(userIdClaim instanceof Number userIdNumber)) {
            throw new IllegalArgumentException("JWT userId must be numeric");
        }
        long userId;
        try {
            userId = new BigDecimal(userIdNumber.toString()).longValueExact();
        } catch (ArithmeticException e) {
            throw new IllegalArgumentException("JWT userId must be a whole number", e);
        }

        Object rolesClaim = jwt.getClaims().get("roles");
        if (!(rolesClaim instanceof List<?> roleNames) || roleNames.isEmpty()
                || roleNames.stream().anyMatch(role -> !"ROLE_USER".equals(role)
                        && !"ROLE_ADMIN".equals(role))) {
            throw new IllegalArgumentException("JWT roles are invalid");
        }
        Set<String> roles = roleNames.stream().map(String.class::cast)
                .collect(java.util.stream.Collectors.toUnmodifiableSet());

        if (jwt.getExpiresAt() == null) {
            throw new IllegalArgumentException("JWT expiration is required");
        }
        session.authenticate(userId, roles, jwt.getExpiresAt());

        ObjectNode result = objectMapper.createObjectNode();
        result.put("userId", session.getUserId());
        result.set("roles", objectMapper.valueToTree(session.getRoles()));
        result.put("expiresAt", session.getExpiresAt().toString());
        return result;
    }
}
