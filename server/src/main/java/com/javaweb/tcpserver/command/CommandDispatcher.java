package com.javaweb.tcpserver.command;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.javaweb.customExceptions.DataNotFoundException;
import com.javaweb.customExceptions.ConflictException;
import com.javaweb.tcpserver.session.ClientSession;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@Slf4j
public class CommandDispatcher {
    private final ObjectMapper objectMapper;
    private final AuthCommandHandler authCommandHandler;
    private final AuctionCommandHandler auctionCommandHandler;
// lấy nhãn của requet và gọi method thích hợp
    public JsonNode dispatch(ClientSession session, JsonNode request) {
        if (request == null || !request.isObject()) {
            return error(null, "INVALID_MESSAGE", "Request must be a JSON object");
        }
        JsonNode requestIdNode = request.path("requestId");
        String requestId = requestIdNode.isTextual() ? requestIdNode.textValue() : null;
        if (requestId == null || requestId.isBlank()) {
            return error(null, "INVALID_MESSAGE", "requestId must be a non-empty string");
        }
        if (!"REQUEST".equals(request.path("type").asText())) {
            return error(requestId, "INVALID_MESSAGE", "type must be REQUEST");
        }
        JsonNode commandNode = request.path("command");
        if (!commandNode.isTextual() || commandNode.textValue().isBlank()) {
            return error(requestId, "INVALID_MESSAGE", "command must be a non-empty string");
        }
        if (!request.path("payload").isObject()) {
            return error(requestId, "INVALID_MESSAGE", "payload must be a JSON object");
        }
        TcpCommand command;
        try {
            command = TcpCommand.valueOf(commandNode.textValue());
        } catch (IllegalArgumentException e) {
            return error(requestId, "UNKNOWN_COMMAND", "Command is not supported");
        }
        if (command == TcpCommand.PING) {
            return pong(requestId);
        }
        if (command == TcpCommand.AUTH) {
            try {
                JsonNode payload = authCommandHandler.handle(session, request.path("payload"));
                ObjectNode response = response(requestId, "OK");
                response.set("payload", payload);
                return response;
            } catch (JwtException | IllegalArgumentException e) {
                session.clearAuthentication();
                return error(requestId, "UNAUTHORIZED", "Invalid or expired authentication token");
            }
        }
        if (!session.isAuthenticated()) {
            return error(requestId, "UNAUTHORIZED", "Authentication required or token expired");
        }
        if (!session.hasRole("ROLE_USER") && !session.hasRole("ROLE_ADMIN")) {
            return error(requestId, "FORBIDDEN", "User role is required");
        }
        try {
            JsonNode payload;
            switch (command) {
                case JOIN_AUCTION -> payload = auctionCommandHandler.join(session, request.path("payload"));
                case LEAVE_AUCTION -> payload = auctionCommandHandler.leave(session, request.path("payload"));
                case PLACE_BID -> payload = auctionCommandHandler.placeBid(session, request.path("payload"), requestId);
                default -> {

                    return error(requestId, "UNKNOWN_COMMAND", "Command is not implemented yet");
                }
            }
            ObjectNode response = response(requestId, "OK");
            response.set("payload", payload);
            return response;
        } catch (AccessDeniedException e) {
            return error(requestId, "FORBIDDEN", "User is not allowed to perform this action");
        } catch (DataNotFoundException e) {
            return error(requestId, "AUCTION_NOT_FOUND", "Auction was not found");
        } catch (ConflictException e) {
            return error(requestId, "CONFLICT", e.getMessage());
        } catch (IllegalArgumentException e) {
            return error(requestId, "INVALID_MESSAGE", e.getMessage());
        } catch (RuntimeException e) {
            log.error("Auction command {} failed for request {}", command, requestId, e);
            return error(requestId, "SERVER_ERROR", "Could not process auction command");
        }
    }

    private JsonNode pong(String requestId) {
        ObjectNode response = response(requestId, "OK");
        response.putObject("payload").put("message", "PONG");
        return response;
    }

    private JsonNode error(String requestId, String code, String message) {
        ObjectNode response = response(requestId, "ERROR");
        ObjectNode error = response.putObject("error");
        error.put("code", code);
        error.put("message", message);
        return response;
    }

    private ObjectNode response(String requestId, String status) {
        ObjectNode response = objectMapper.createObjectNode();
        response.put("type", "RESPONSE");
        response.put("requestId", requestId);
        response.put("status", status);
        return response;
    }
}
