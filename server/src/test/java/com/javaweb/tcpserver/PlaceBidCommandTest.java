package com.javaweb.tcpserver;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.javaweb.customExceptions.ConflictException;
import com.javaweb.customExceptions.DataNotFoundException;
import com.javaweb.model.request.BidRequest;
import com.javaweb.service.AuctionService;
import com.javaweb.tcpserver.command.*;
import com.javaweb.tcpserver.room.AuctionRoomManager;
import com.javaweb.tcpserver.session.ClientSession;
import java.net.Socket;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;

class PlaceBidCommandTest {
    private final ObjectMapper mapper = new ObjectMapper();
    private final AuctionService service = mock(AuctionService.class);
    private final CommandDispatcher dispatcher = new CommandDispatcher(mapper,
            mock(AuthCommandHandler.class), new AuctionCommandHandler(service, new AuctionRoomManager(), mapper));
    private final String requestId = UUID.randomUUID().toString();

    @Test
    void usesSessionUserAndEnvelopeRequestIdInsteadOfPayloadIdentity() throws Exception {
        when(service.placeBid(eq(101L), eq(25L), any())).thenReturn("Đặt giá thành công");
        try (ClientSession session = authenticated()) {
            JsonNode payload = mapper.createObjectNode().put("auctionId", 101).put("amount", 110)
                    .put("userId", 999).put("requestId", UUID.randomUUID().toString());
            JsonNode result = dispatcher.dispatch(session, request(requestId, payload));
            assertEquals("OK", result.path("status").asText());
            assertEquals(requestId, result.path("requestId").asText());
            assertEquals("Đặt giá thành công", result.path("payload").path("message").asText());
            verify(service).placeBid(eq(101L), eq(25L), argThat(dto -> dto.getAmount() == 110L
                    && dto.getRequestId().equals(UUID.fromString(requestId))));
        }
    }

    @Test
    void malformedNumbersAndUuidNeverReachService() throws Exception {
        try (ClientSession session = authenticated()) {
            for (String field : new String[] {"auctionId", "amount"}) {
                for (JsonNode invalid : mapper.readTree("[null,0,-1,1.5,\"110\",9223372036854775808]")) {
                    JsonNode payload = mapper.createObjectNode().put("auctionId", 101).put("amount", 110)
                            .set(field, invalid);
                    assertEquals("INVALID_MESSAGE", dispatcher.dispatch(session, request(requestId, payload))
                            .path("error").path("code").asText());
                }
            }
            for (String badId : new String[] {"bid-1", "1-1-1-1-1", "not-a-uuid"}) {
                assertEquals("INVALID_MESSAGE", dispatcher.dispatch(session, request(badId,
                        mapper.createObjectNode().put("auctionId", 101).put("amount", 110)))
                        .path("error").path("code").asText());
            }
            verifyNoInteractions(service);
        }
    }

    @Test
    void unauthenticatedBidDoesNotReachService() throws Exception {
        try (ClientSession session = new ClientSession(new Socket())) {
            JsonNode response = dispatcher.dispatch(session, request(requestId,
                    mapper.createObjectNode().put("auctionId", 101).put("amount", 110)));
            assertEquals("UNAUTHORIZED", response.path("error").path("code").asText());
            verifyNoInteractions(service);
        }
    }

    @Test
    void domainFailuresReturnErrorsWithOriginalRequestId() throws Exception {
        try (ClientSession session = authenticated()) {
            RuntimeException[] failures = {new ConflictException("Giá đặt quá thấp"),
                    new DataNotFoundException("Auction missing"), new AccessDeniedException("Inactive user")};
            String[] codes = {"CONFLICT", "AUCTION_NOT_FOUND", "FORBIDDEN"};
            for (int i = 0; i < failures.length; i++) {
                reset(service);
                when(service.placeBid(eq(101L), eq(25L), any(BidRequest.class))).thenThrow(failures[i]);
                JsonNode response = dispatcher.dispatch(session, request(requestId,
                        mapper.createObjectNode().put("auctionId", 101).put("amount", 110)));
                assertEquals("ERROR", response.path("status").asText());
                assertEquals(requestId, response.path("requestId").asText());
                assertEquals(codes[i], response.path("error").path("code").asText());
            }
        }
    }

    private ClientSession authenticated() {
        ClientSession session = new ClientSession(new Socket());
        session.authenticate(25L, Set.of("ROLE_USER"), Instant.now().plusSeconds(300));
        return session;
    }

    private JsonNode request(String id, JsonNode payload) {
        return mapper.createObjectNode().put("type", "REQUEST").put("requestId", id)
                .put("command", "PLACE_BID").set("payload", payload);
    }
}
