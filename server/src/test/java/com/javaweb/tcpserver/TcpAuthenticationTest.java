package com.javaweb.tcpserver;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.javaweb.security.JwtProvider;
import com.javaweb.model.response.AuctionResponse;
import com.javaweb.model.request.BidRequest;
import com.javaweb.service.AuctionService;
import com.javaweb.tcpserver.command.AuctionCommandHandler;
import com.javaweb.tcpserver.command.AuthCommandHandler;
import com.javaweb.tcpserver.command.CommandDispatcher;
import com.javaweb.tcpserver.core.ConnectionAcceptor;
import com.javaweb.tcpserver.protocol.MessageDecoder;
import com.javaweb.tcpserver.protocol.MessageEncoder;
import com.javaweb.tcpserver.room.AuctionRoomManager;
import com.javaweb.tcpserver.session.ClientSession;
import com.javaweb.tcpserver.session.ClientSessionManager;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.*;

class TcpAuthenticationTest {
    // Test fixture only; never used by the application configuration.
    private static final String TEST_KEY = "tcp-auth-test-fixture-key-32-bytes-minimum";
    private final ObjectMapper mapper = new ObjectMapper();
    private final JwtProvider provider = new JwtProvider(TEST_KEY, "tcp-test", 5);
    private final AuctionRoomManager roomManager = new AuctionRoomManager();
    private final AuctionService auctionService = mock(AuctionService.class);
    private final CommandDispatcher dispatcher = new CommandDispatcher(mapper,
            new AuthCommandHandler(provider, mapper, roomManager),
            new AuctionCommandHandler(auctionService, roomManager, mapper));
    private final MessageDecoder decoder = new MessageDecoder(mapper);
    private final MessageEncoder encoder = new MessageEncoder(mapper);

    @Test
    void validAuthStoresClaimsAndDoesNotAuthenticateAnotherConnection() throws Exception {
        try (ClientSession session = new ClientSession(new Socket());
                ClientSession other = new ClientSession(new Socket())) {
            assertFalse(session.isAuthenticated());
            JsonNode result = dispatcher.dispatch(session, auth(token(TEST_KEY, "tcp-test",
                    Instant.now().plusSeconds(300), 25L, List.of("ROLE_USER"))));
            assertEquals("OK", result.path("status").asText());
            assertEquals("r1", result.path("requestId").asText());
            assertEquals(25L, session.getUserId());
            assertTrue(session.hasRole("ROLE_USER"));
            assertFalse(session.hasRole("ROLE_ADMIN"));
            assertFalse(other.isAuthenticated());
        }
    }

    @Test
    void invalidSignatureClearsPreviousAuthentication() throws Exception {
        try (ClientSession session = new ClientSession(new Socket())) {
            session.authenticate(25L, Set.of("ROLE_USER"), Instant.now().plusSeconds(300));
            roomManager.joinRoom(101L, session);
            JsonNode result = dispatcher.dispatch(session, auth(token(
                    "different-test-signing-key-32-bytes-minimum", "tcp-test",
                    Instant.now().plusSeconds(300), 25L, List.of("ROLE_USER"))));
            assertEquals("UNAUTHORIZED", result.path("error").path("code").asText());
            assertFalse(session.isAuthenticated());
            assertNull(session.getUserId());
            assertTrue(roomManager.getMembers(101L).isEmpty());
        }
    }

    @Test
    void expiredTokenAndWrongIssuerAreRejected() throws Exception {
        try (ClientSession session = new ClientSession(new Socket())) {
            for (String jwt : List.of(
                    token(TEST_KEY, "tcp-test", Instant.now().minusSeconds(120), 25L, List.of("ROLE_USER")),
                    token(TEST_KEY, "other-issuer", Instant.now().plusSeconds(300), 25L, List.of("ROLE_USER")))) {
                assertEquals("UNAUTHORIZED", dispatcher.dispatch(session, auth(jwt))
                        .path("error").path("code").asText());
                assertFalse(session.isAuthenticated());
            }
        }
    }

    @Test
    void invalidIdentityClaimsAreRejected() throws Exception {
        try (ClientSession session = new ClientSession(new Socket())) {
            for (String jwt : List.of(
                    token(TEST_KEY, "tcp-test", Instant.now().plusSeconds(300), 25.5, List.of("ROLE_USER")),
                    token(TEST_KEY, "tcp-test", Instant.now().plusSeconds(300), 25L, List.of("ADMIN")))) {
                assertEquals("UNAUTHORIZED", dispatcher.dispatch(session, auth(jwt))
                        .path("error").path("code").asText());
                assertFalse(session.isAuthenticated());
            }
        }
    }

    @Test
    void pingIsPublicButAuctionCommandsRequireAuth() throws Exception {
        try (ClientSession session = new ClientSession(new Socket())) {
            assertEquals("PONG", dispatcher.dispatch(session, request("PING", mapper.createObjectNode()))
                    .path("payload").path("message").asText());
            assertEquals("UNAUTHORIZED", dispatcher.dispatch(session,
                    request("PLACE_BID", mapper.createObjectNode()))
                    .path("error").path("code").asText());
            assertEquals("UNKNOWN_COMMAND", dispatcher.dispatch(session,
                    request("NO_SUCH_COMMAND", mapper.createObjectNode()))
                    .path("error").path("code").asText());
        }
    }

    @Test
    void handlerReturnsFramedResponsesOverTcpAndCleansUpOnDisconnect() throws Exception {
        Set<Socket> clients = ConcurrentHashMap.newKeySet();
        ClientSessionManager sessionManager = new ClientSessionManager();
        var executor = Executors.newVirtualThreadPerTaskExecutor();
        ServerSocket listener = new ServerSocket(0, 50, InetAddress.getLoopbackAddress());
        Thread acceptor = Thread.ofPlatform().start(new ConnectionAcceptor(
                listener, executor, clients, decoder, encoder, dispatcher, sessionManager, roomManager));
        try (Socket client = new Socket(InetAddress.getLoopbackAddress(), listener.getLocalPort())) {
            client.setSoTimeout(3000);
            DataInputStream input = new DataInputStream(client.getInputStream());
            DataOutputStream output = new DataOutputStream(client.getOutputStream());
            encoder.encode(output, request("PLACE_BID", mapper.createObjectNode()));
            assertEquals("UNAUTHORIZED", decoder.decode(input).path("error").path("code").asText());
            assertEquals(1, sessionManager.size());
            ClientSession registered = sessionManager.getAllSessions().getFirst();
            assertFalse(registered.isAuthenticated());
            assertSame(registered, sessionManager.findById(registered.getSessionId()).orElseThrow());
            encoder.encode(output, auth(token(TEST_KEY, "tcp-test",
                    Instant.now().plusSeconds(300), 25L, List.of("ROLE_USER"))));
            JsonNode response = decoder.decode(input);
            assertEquals("OK", response.path("status").asText());
            assertEquals(25L, response.path("payload").path("userId").asLong());
            assertTrue(registered.isAuthenticated());
            for (long auctionId : List.of(101L, 102L)) {
                AuctionResponse snapshot = new AuctionResponse();
                snapshot.setId(auctionId);
                snapshot.setCurrentPrice(7000000L);
                when(auctionService.getAuctionById(auctionId)).thenReturn(snapshot);
                encoder.encode(output, request("JOIN_AUCTION",
                        mapper.createObjectNode().put("auctionId", auctionId)));
                JsonNode joined = decoder.decode(input);
                assertEquals("OK", joined.path("status").asText());
                assertEquals("r1", joined.path("requestId").asText());
                assertEquals(auctionId, joined.path("payload").path("snapshot").path("id").asLong());
                assertEquals(Set.of(registered), roomManager.getMembers(auctionId));
            }
            String bidId = UUID.randomUUID().toString();
            when(auctionService.placeBid(eq(101L), eq(25L), any(BidRequest.class)))
                    .thenReturn("Đặt giá thành công");
            JsonNode bid = mapper.createObjectNode().put("type", "REQUEST").put("requestId", bidId)
                    .put("command", "PLACE_BID").set("payload", mapper.createObjectNode()
                            .put("auctionId", 101L).put("amount", 7100000L).put("userId", 999L));
            encoder.encode(output, bid);
            JsonNode bidResponse = decoder.decode(input);
            assertEquals("OK", bidResponse.path("status").asText());
            assertEquals(bidId, bidResponse.path("requestId").asText());
            assertEquals("Đặt giá thành công", bidResponse.path("payload").path("message").asText());
            verify(auctionService).placeBid(eq(101L), eq(25L), argThat(dto ->
                    dto.getAmount() == 7100000L && dto.getRequestId().equals(UUID.fromString(bidId))));

            encoder.encode(output, request("LEAVE_AUCTION", mapper.createObjectNode().put("auctionId", 101L)));
            assertEquals("OK", decoder.decode(input).path("status").asText());
            assertTrue(roomManager.getMembers(101L).isEmpty());
            assertEquals(Set.of(registered), roomManager.getMembers(102L));
            encoder.encode(output, request("PING", mapper.createObjectNode()));
            assertEquals("PONG", decoder.decode(input).path("payload").path("message").asText());
            assertResponsesAndEventsShareOutput(registered, input, output, executor);
        } finally {
            listener.close();
            acceptor.join(3000);
            for (Socket socket : clients) {
                socket.close();
            }
            executor.shutdownNow();
            assertTrue(executor.awaitTermination(3, TimeUnit.SECONDS));
        }
        assertFalse(acceptor.isAlive());
        assertTrue(clients.isEmpty());
        assertEquals(0, sessionManager.size());
        assertTrue(roomManager.getMembers(101L).isEmpty());
        assertTrue(roomManager.getMembers(102L).isEmpty());
    }

    @Test
    void managerKeepsSeparateSessionsForSameUserAndDoesNotCloseOnRemove() throws Exception {
        ClientSessionManager manager = new ClientSessionManager();
        try (ClientSession first = new ClientSession(new Socket());
                ClientSession second = new ClientSession(new Socket())) {
            first.authenticate(25L, Set.of("ROLE_USER"), Instant.now().plusSeconds(300));
            second.authenticate(25L, Set.of("ROLE_USER"), Instant.now().plusSeconds(300));
            manager.register(first);
            manager.register(second);
            assertEquals(2, manager.size());
            assertThrows(IllegalStateException.class, () -> manager.register(first));
            var snapshot = manager.getAllSessions();
            assertThrows(UnsupportedOperationException.class, snapshot::clear);

            manager.remove(first.getSessionId());
            assertTrue(manager.findById(first.getSessionId()).isEmpty());
            assertSame(second, manager.findById(second.getSessionId()).orElseThrow());
            assertEquals(1, manager.size());
            assertFalse(first.getSocket().isClosed());
            assertEquals(2, snapshot.size());
            manager.remove(second.getSessionId());
        }
    }

    private void assertResponsesAndEventsShareOutput(ClientSession session, DataInputStream input,
            DataOutputStream clientOutput, ExecutorService executor) throws Exception {
        DataOutputStream serverOutput = session.getOutputStream();
        assertSame(serverOutput, session.getOutputStream());
        int count = 40;
        String marker = "x".repeat(8192);
        CountDownLatch start = new CountDownLatch(1);
        var events = executor.submit(() -> {
            start.await();
            for (int i = 0; i < count; i++) {
                JsonNode event = mapper.createObjectNode().put("type", "EVENT").put("sequence", i)
                        .set("payload", mapper.createObjectNode().put("marker", marker));
                encoder.encode(session.getOutputStream(), event);
            }
            return null;
        });
        var requests = executor.submit(() -> {
            start.await();
            for (int i = 0; i < count; i++) {
                var ping = mapper.createObjectNode().put("type", "REQUEST")
                        .put("requestId", "concurrent-ping-" + i).put("command", "PING");
                ping.putObject("payload");
                encoder.encode(clientOutput, ping);
            }
            return null;
        });

        start.countDown();
        Set<Integer> eventSequences = new HashSet<>();
        Set<String> responseIds = new HashSet<>();
        for (int i = 0; i < count * 2; i++) {
            JsonNode message = decoder.decode(input);
            if ("EVENT".equals(message.path("type").asText())) {
                assertEquals(marker, message.path("payload").path("marker").asText());
                assertTrue(eventSequences.add(message.path("sequence").asInt()));
            } else {
                assertEquals("RESPONSE", message.path("type").asText());
                assertEquals("OK", message.path("status").asText());
                assertEquals("PONG", message.path("payload").path("message").asText());
                assertTrue(responseIds.add(message.path("requestId").asText()));
            }
        }
        events.get(3, TimeUnit.SECONDS);
        requests.get(3, TimeUnit.SECONDS);
        assertEquals(count, eventSequences.size());
        assertEquals(count, responseIds.size());
        for (int i = 0; i < count; i++) {
            assertTrue(eventSequences.contains(i));
            assertTrue(responseIds.contains("concurrent-ping-" + i));
        }
    }

    private JsonNode request(String command, JsonNode payload) {
        return mapper.createObjectNode().put("type", "REQUEST").put("requestId", "r1")
                .put("command", command).set("payload", payload);
    }

    private JsonNode auth(String token) {
        return request("AUTH", mapper.createObjectNode().put("token", token));
    }

    private String token(String key, String issuer, Instant expiresAt, Number userId, List<String> roles) {
        var encoder = new NimbusJwtEncoder(new ImmutableSecret<>(key.getBytes(StandardCharsets.UTF_8)));
        JwtClaimsSet claims = JwtClaimsSet.builder().issuer(issuer).subject("test-user")
                .issuedAt(Instant.now().minusSeconds(300)).expiresAt(expiresAt)
                .claim("userId", userId).claim("roles", roles).build();
        return encoder.encode(JwtEncoderParameters.from(
                JwsHeader.with(MacAlgorithm.HS256).build(), claims)).getTokenValue();
    }
}
