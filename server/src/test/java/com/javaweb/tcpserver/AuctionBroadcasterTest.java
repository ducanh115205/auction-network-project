package com.javaweb.tcpserver;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.javaweb.enums.AuctionStatus;
import com.javaweb.tcpserver.broadcast.AuctionBroadcaster;
import com.javaweb.tcpserver.event.AuctionEvent;
import com.javaweb.tcpserver.event.AuctionEventType;
import com.javaweb.tcpserver.protocol.MessageDecoder;
import com.javaweb.tcpserver.protocol.MessageEncoder;
import com.javaweb.tcpserver.room.AuctionRoomManager;
import com.javaweb.tcpserver.session.ClientSession;
import java.io.DataInputStream;
import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class AuctionBroadcasterTest {
    private final ObjectMapper mapper = new ObjectMapper().findAndRegisterModules()
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
    private final MessageEncoder encoder = new MessageEncoder(mapper);
    private final MessageDecoder decoder = new MessageDecoder(mapper);
    private final AuctionRoomManager rooms = new AuctionRoomManager();
    private final AuctionBroadcaster broadcaster = new AuctionBroadcaster(rooms, mapper, encoder);

    @Test
    void sendsFramedEventToEveryMemberOfTheMatchingRoomOnly() throws Exception {
        try (Connection first = connect(true);
                Connection second = connect(true);
                Connection otherRoom = connect(true)) {
            rooms.joinRoom(101L, first.session());
            rooms.joinRoom(101L, second.session());
            rooms.joinRoom(102L, otherRoom.session());
            AuctionEvent event = event(AuctionEventType.BID_ACCEPTED, AuctionStatus.ACTIVE, null);

            broadcaster.broadcast(event);

            JsonNode message = read(first);
            assertEquals(message, read(second));
            assertEquals("EVENT", message.path("type").asText());
            assertEquals("BID_ACCEPTED", message.path("eventType").asText());
            assertEquals(101L, message.path("auctionId").asLong());
            assertEquals(event.getOccurredAt().toString(), message.path("occurredAt").asText());
            JsonNode payload = message.path("payload");
            assertEquals(200000L, payload.path("currentPrice").asLong());
            assertEquals("ACTIVE", payload.path("status").asText());
            assertEquals(25L, payload.path("winningUserId").asLong());
            assertEquals("2026-11-12T23:00:00", payload.path("endTime").asText());
            assertTrue(payload.path("cancelReason").isNull());
            assertThrows(SocketTimeoutException.class, () -> read(otherRoom));
        }
    }

    @Test
    void skipsUnauthenticatedClosedAndExpiredSessionsAndRemovesTheirMemberships() throws Exception {
        try (Connection healthy = connect(true);
                Connection unauthenticated = connect(false);
                Connection closed = connect(true);
                Connection expiredConnection = connect(true)) {
            ClientSession expired = spy(expiredConnection.session());
            doReturn(false).when(expired).isAuthenticated();
            for (ClientSession session : List.of(healthy.session(), unauthenticated.session(),
                    closed.session(), expired)) {
                rooms.joinRoom(101L, session);
                rooms.joinRoom(102L, session);
            }
            closed.session().close();

            broadcaster.broadcast(event(AuctionEventType.BID_ACCEPTED, AuctionStatus.ACTIVE, null));

            assertEquals("EVENT", read(healthy).path("type").asText());
            assertThrows(SocketTimeoutException.class, () -> read(unauthenticated));
            assertThrows(SocketTimeoutException.class, () -> read(expiredConnection));
            assertEquals(Set.of(healthy.session()), rooms.getMembers(101L));
            assertEquals(Set.of(healthy.session()), rooms.getMembers(102L));
            assertFalse(unauthenticated.session().getSocket().isClosed());
            assertFalse(expiredConnection.session().getSocket().isClosed());
        }
    }

    @Test
    void failedRecipientIsClosedAndDoesNotPreventSendingToTheNextMember() throws Exception {
        AuctionRoomManager orderedRooms = spy(new AuctionRoomManager());
        Socket brokenSocket = mock(Socket.class);
        when(brokenSocket.getOutputStream()).thenThrow(new SocketException("Connection reset"));
        try (ClientSession broken = new ClientSession(brokenSocket);
                Connection healthy = connect(true)) {
            broken.authenticate(25L, Set.of("ROLE_USER"), Instant.now().plusSeconds(300));
            orderedRooms.joinRoom(101L, broken);
            orderedRooms.joinRoom(101L, healthy.session());
            orderedRooms.joinRoom(102L, broken);
            doReturn(new LinkedHashSet<>(List.of(broken, healthy.session())))
                    .when(orderedRooms).getMembers(101L);
            AuctionBroadcaster ordered = new AuctionBroadcaster(orderedRooms, mapper, encoder);

            ordered.broadcast(event(AuctionEventType.BID_ACCEPTED, AuctionStatus.ACTIVE, null));

            assertEquals("BID_ACCEPTED", read(healthy).path("eventType").asText());
            verify(brokenSocket).close();
            assertFalse(broken.isAuthenticated());
            assertTrue(orderedRooms.getMembers(102L).isEmpty());
            verify(orderedRooms).leaveAll(broken);
            assertFalse(healthy.session().getSocket().isClosed());
        }
    }

    @Test
    void sendsLifecycleEventsWithTheCapturedStateAndCancellationReason() throws Exception {
        try (Connection client = connect(true)) {
            rooms.joinRoom(101L, client.session());
            AuctionEventType[] types = {AuctionEventType.AUCTION_STARTED, AuctionEventType.AUCTION_PAUSED,
                    AuctionEventType.AUCTION_RESUMED, AuctionEventType.AUCTION_CANCELLED,
                    AuctionEventType.AUCTION_ENDED};
            AuctionStatus[] statuses = {AuctionStatus.ACTIVE, AuctionStatus.PAUSED, AuctionStatus.ACTIVE,
                    AuctionStatus.CANCELLED, AuctionStatus.ENDED};
            for (int i = 0; i < types.length; i++) {
                String reason = types[i] == AuctionEventType.AUCTION_CANCELLED ? "Người bán hủy phiên" : null;
                broadcaster.broadcast(event(types[i], statuses[i], reason));
                JsonNode message = read(client);
                assertEquals(types[i].name(), message.path("eventType").asText());
                assertEquals(statuses[i].name(), message.path("payload").path("status").asText());
                if (reason != null) {
                    assertEquals(reason, message.path("payload").path("cancelReason").asText());
                }
            }
        }
    }

    private AuctionEvent event(AuctionEventType type, AuctionStatus status, String reason) {
        return new AuctionEvent(type, 101L, new AuctionEvent.Data(200000L, status, 25L,
                LocalDateTime.of(2026, 11, 12, 23, 0), reason));
    }

    private Connection connect(boolean authenticate) throws IOException {
        try (ServerSocket listener = new ServerSocket(0, 50, InetAddress.getLoopbackAddress())) {
            Socket client = new Socket(InetAddress.getLoopbackAddress(), listener.getLocalPort());
            try {
                client.setSoTimeout(200);
                ClientSession session = new ClientSession(listener.accept());
                if (authenticate) {
                    session.authenticate(25L, Set.of("ROLE_USER"), Instant.now().plusSeconds(300));
                }
                return new Connection(client, session);
            } catch (IOException | RuntimeException e) {
                client.close();
                throw e;
            }
        }
    }

    private JsonNode read(Connection connection) throws IOException {
        return decoder.decode(new DataInputStream(connection.client().getInputStream()));
    }

    private record Connection(Socket client, ClientSession session) implements AutoCloseable {
        @Override
        public void close() throws IOException {
            try {
                session.close();
            } finally {
                client.close();
            }
        }
    }
}
