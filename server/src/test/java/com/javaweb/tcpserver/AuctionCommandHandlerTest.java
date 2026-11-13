package com.javaweb.tcpserver;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.javaweb.customExceptions.DataNotFoundException;
import com.javaweb.enums.AuctionStatus;
import com.javaweb.model.response.AuctionResponse;
import com.javaweb.service.AuctionService;
import com.javaweb.tcpserver.command.AuctionCommandHandler;
import com.javaweb.tcpserver.command.AuthCommandHandler;
import com.javaweb.tcpserver.command.CommandDispatcher;
import com.javaweb.tcpserver.room.AuctionRoomManager;
import com.javaweb.tcpserver.session.ClientSession;
import java.net.Socket;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.Set;
import org.junit.jupiter.api.Test;

class AuctionCommandHandlerTest {
    private final ObjectMapper mapper = new ObjectMapper().findAndRegisterModules()
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
    private final AuctionService service = mock(AuctionService.class);
    private final AuctionRoomManager rooms = new AuctionRoomManager();
    private final CommandDispatcher dispatcher = new CommandDispatcher(mapper,
            mock(AuthCommandHandler.class), new AuctionCommandHandler(service, rooms, mapper));

    @Test
    void joinUsesExistingServiceAndReturnsSnapshotWithoutDuplicateMembership() throws Exception {
        AuctionResponse snapshot = new AuctionResponse();
        snapshot.setId(101L);
        snapshot.setCurrentPrice(7000000L);
        snapshot.setStatus(AuctionStatus.ACTIVE);
        snapshot.setStartTime(LocalDateTime.of(2026, 11, 11, 20, 0));
        try (ClientSession session = authenticatedSession()) {
            when(service.getAuctionById(101L)).thenAnswer(call -> {
                assertTrue(rooms.getMembers(101L).contains(session),
                        "JOIN must subscribe before querying the snapshot");
                assertFalse(Thread.holdsLock(rooms), "Do not hold the room lock during the database query");
                return snapshot;
            });
            for (int i = 0; i < 2; i++) {
                JsonNode response = dispatcher.dispatch(session,
                        request("JOIN_AUCTION", mapper.createObjectNode().put("auctionId", 101L)));
                assertEquals("OK", response.path("status").asText());
                assertEquals("room-1", response.path("requestId").asText());
                JsonNode payload = response.path("payload");
                assertEquals(101L, payload.path("auctionId").asLong());
                assertEquals(7000000L, payload.path("snapshot").path("currentPrice").asLong());
                assertEquals("ACTIVE", payload.path("snapshot").path("status").asText());
                assertEquals("2026-11-11T20:00:00", payload.path("snapshot").path("startTime").asText());
            }
            assertEquals(Set.of(session), rooms.getMembers(101L));
            verify(service, times(2)).getAuctionById(101L);
        }
    }

    @Test
    void leaveIsIdempotentDoesNotQueryDatabaseAndKeepsOtherClients() throws Exception {
        try (ClientSession first = authenticatedSession();
                ClientSession second = authenticatedSession()) {
            rooms.joinRoom(101L, first);
            rooms.joinRoom(101L, second);
            for (int i = 0; i < 2; i++) {
                JsonNode response = dispatcher.dispatch(first,
                        request("LEAVE_AUCTION", mapper.createObjectNode().put("auctionId", 101L)));
                assertEquals("OK", response.path("status").asText());
                assertEquals(101L, response.path("payload").path("auctionId").asLong());
            }
            assertEquals(Set.of(second), rooms.getMembers(101L));
            verifyNoInteractions(service);
        }
    }

    @Test
    void invalidAuctionIdsAreRejectedBeforeCallingService() throws Exception {
        JsonNode invalidIds = mapper.readTree("[null,\"101\",1.5,0,-1,9223372036854775808]");
        try (ClientSession session = authenticatedSession()) {
            for (String command : new String[] {"JOIN_AUCTION", "LEAVE_AUCTION"}) {
                JsonNode missing = dispatcher.dispatch(session, request(command, mapper.createObjectNode()));
                assertEquals("INVALID_MESSAGE", missing.path("error").path("code").asText());
                for (JsonNode id : invalidIds) {
                    JsonNode response = dispatcher.dispatch(session,
                            request(command, mapper.createObjectNode().set("auctionId", id)));
                    assertEquals("INVALID_MESSAGE", response.path("error").path("code").asText());
                }
            }
            verifyNoInteractions(service);
        }
    }

    @Test
    void missingAuctionReturnsErrorWithoutAddingMembership() throws Exception {
        when(service.getAuctionById(101L)).thenThrow(new DataNotFoundException("Not found"));
        try (ClientSession session = authenticatedSession()) {
            rooms.joinRoom(102L, session);
            JsonNode response = dispatcher.dispatch(session,
                    request("JOIN_AUCTION", mapper.createObjectNode().put("auctionId", 101L)));
            assertEquals("AUCTION_NOT_FOUND", response.path("error").path("code").asText());
            assertEquals("room-1", response.path("requestId").asText());
            assertTrue(rooms.getMembers(101L).isEmpty());
            assertEquals(Set.of(session), rooms.getMembers(102L));
        }
    }

    @Test
    void failedRepeatedJoinKeepsExistingMembershipAndOtherMembers() throws Exception {
        when(service.getAuctionById(101L)).thenThrow(new DataNotFoundException("Not found"));
        try (ClientSession session = authenticatedSession();
                ClientSession other = authenticatedSession()) {
            rooms.joinRoom(101L, session);
            rooms.joinRoom(101L, other);
            rooms.joinRoom(102L, session);

            JsonNode response = dispatcher.dispatch(session,
                    request("JOIN_AUCTION", mapper.createObjectNode().put("auctionId", 101L)));

            assertEquals("AUCTION_NOT_FOUND", response.path("error").path("code").asText());
            assertEquals(Set.of(session, other), rooms.getMembers(101L));
            assertEquals(Set.of(session), rooms.getMembers(102L));
        }
    }

    @Test
    void serializationFailureRemovesNewMembershipButPreservesAnExistingOne() throws Exception {
        ObjectMapper failingMapper = spy(mapper);
        doThrow(new IllegalArgumentException("Simulate serialization failure"))
                .when(failingMapper).valueToTree(any(AuctionResponse.class));
        AuctionCommandHandler handler = new AuctionCommandHandler(service, rooms, failingMapper);
        when(service.getAuctionById(101L)).thenReturn(new AuctionResponse());
        JsonNode payload = mapper.createObjectNode().put("auctionId", 101L);
        try (ClientSession newlyJoining = authenticatedSession();
                ClientSession alreadyJoined = authenticatedSession()) {
            assertThrows(IllegalStateException.class, () -> handler.join(newlyJoining, payload));
            assertTrue(rooms.getMembers(101L).isEmpty());

            rooms.joinRoom(101L, alreadyJoined);
            assertThrows(IllegalStateException.class, () -> handler.join(alreadyJoined, payload));
            assertEquals(Set.of(alreadyJoined), rooms.getMembers(101L));
        }
    }

    @Test
    void nullSnapshotDoesNotLeaveANewMembershipBehind() throws Exception {
        AuctionCommandHandler handler = new AuctionCommandHandler(service, rooms, mapper);
        try (ClientSession session = authenticatedSession()) {
            assertThrows(IllegalStateException.class,
                    () -> handler.join(session, mapper.createObjectNode().put("auctionId", 101L)));
            assertTrue(rooms.getMembers(101L).isEmpty());
        }
    }

    @Test
    void unauthenticatedRoomCommandsNeverReachServiceOrChangeMembership() throws Exception {
        try (ClientSession session = new ClientSession(new Socket())) {
            for (String command : new String[] {"JOIN_AUCTION", "LEAVE_AUCTION"}) {
                JsonNode response = dispatcher.dispatch(session,
                        request(command, mapper.createObjectNode().put("auctionId", 101L)));
                assertEquals("UNAUTHORIZED", response.path("error").path("code").asText());
            }
            assertTrue(rooms.getMembers(101L).isEmpty());
            verifyNoInteractions(service);
        }
    }

    private ClientSession authenticatedSession() {
        ClientSession session = new ClientSession(new Socket());
        session.authenticate(25L, Set.of("ROLE_USER"), Instant.now().plusSeconds(300));
        return session;
    }

    private JsonNode request(String command, JsonNode payload) {
        return mapper.createObjectNode().put("type", "REQUEST").put("requestId", "room-1")
                .put("command", command).set("payload", payload);
    }
}
