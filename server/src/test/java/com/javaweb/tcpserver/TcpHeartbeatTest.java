package com.javaweb.tcpserver;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.javaweb.client.config.GatewayProperties;
import com.javaweb.client.connection.GatewayConnectionManager;
import com.javaweb.client.error.GatewayErrorHandler;
import com.javaweb.client.protocol.TcpMessageDecoder;
import com.javaweb.client.protocol.TcpMessageEncoder;
import com.javaweb.tcpserver.command.CommandDispatcher;
import com.javaweb.tcpserver.core.ClientHandler;
import com.javaweb.tcpserver.protocol.MessageDecoder;
import com.javaweb.tcpserver.protocol.MessageEncoder;
import com.javaweb.tcpserver.room.AuctionRoomManager;
import com.javaweb.tcpserver.session.ClientSessionManager;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.Set;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import org.springframework.web.socket.WebSocketSession;

class TcpHeartbeatTest {
    private final ObjectMapper mapper = new ObjectMapper();
    private final MessageEncoder encoder = new MessageEncoder(mapper);
    private final MessageDecoder decoder = new MessageDecoder(mapper);

    @Test
    void matchingPongResetsIdleTimeoutWithoutResponseAndDoesNotNeedAuth() throws Exception {
        try (Link link = new Link()) {
            JsonNode first = decoder.decode(link.input);
            assertEquals("PING", first.path("command").asText());
            encoder.encode(link.output, pong(first.path("requestId").asText()));
            JsonNode next = decoder.decode(link.input);
            // No RESPONSE to PONG; only the next heartbeat after a new idle period.
            assertEquals("PING", next.path("command").asText());
            assertNotEquals(first.path("requestId"), next.path("requestId"));
            encoder.encode(link.output, pong(next.path("requestId").asText()));
            encoder.encode(link.output, mapper.readTree(
                "{\"type\":\"REQUEST\",\"requestId\":\"user-ping\",\"command\":\"PING\",\"payload\":{}}"));
            assertEquals("RESPONSE", decoder.decode(link.input).path("type").asText());
            assertEquals(1, link.sessions.size());
        }
    }

    @Test
    void missingPongClosesSocketAndCleansRegistryAndRoom() throws Exception {
        try (Link link = new Link()) {
            decoder.decode(link.input);
            var session = link.sessions.getAllSessions().getFirst();
            link.rooms.joinRoom(101L, session);
            assertEquals(-1, link.input.read());
            link.worker.get(3, TimeUnit.SECONDS);
            assertEquals(0, link.sessions.size());
            assertTrue(link.clients.isEmpty());
            assertTrue(link.rooms.getMembers(101L).isEmpty());
        }
    }

    @Test
    void wrongPongIdClosesConnection() throws Exception {
        try (Link link = new Link()) {
            decoder.decode(link.input);
            encoder.encode(link.output, pong("wrong-id"));
            assertEquals(-1, link.input.read());
        }
    }

    @Test
    void timeoutInPrefixClosesWithoutSendingHeartbeat() throws Exception {
        try (Link link = new Link()) {
            link.output.writeByte(0);
            link.output.flush();
            assertEquals(-1, link.input.read());
        }
    }

    @Test
    void timeoutInPayloadClosesWithoutSendingHeartbeat() throws Exception {
        try (Link link = new Link()) {
            link.output.writeInt(100);
            link.output.writeByte('{');
            link.output.flush();
            assertEquals(-1, link.input.read());
        }
    }

    @Test
    void otherRequestDoesNotCountAsPong() throws Exception {
        try (Link link = new Link()) {
            decoder.decode(link.input);
            encoder.encode(link.output, mapper.readTree(
                "{\"type\":\"REQUEST\",\"requestId\":\"user-ping\",\"command\":\"PING\",\"payload\":{}}"));
            assertEquals("RESPONSE", decoder.decode(link.input).path("type").asText());
            assertEquals(-1, link.input.read());
        }
    }

    @Test
    void actualGatewayAnswersActualServerAcrossRepeatedHeartbeats() throws Exception {
        CountDownLatch pongs = new CountDownLatch(2);
        MessageDecoder observingDecoder = spy(new MessageDecoder(mapper));
        doAnswer(call -> {
            JsonNode result = (JsonNode) call.callRealMethod();
            if ("PONG".equals(result.path("command").asText())) {
                pongs.countDown();
            }
            return result;
        }).when(observingDecoder).decode(any());
        try (ServerSocket listener = new ServerSocket(0, 50, InetAddress.getLoopbackAddress());
                ExecutorService workers = Executors.newVirtualThreadPerTaskExecutor()) {
            listener.setSoTimeout(3000);
            var gateway = new GatewayConnectionManager(
                new GatewayProperties(listener.getInetAddress().getHostAddress(), listener.getLocalPort(), 3000, 10000),
                new TcpMessageEncoder(mapper), new TcpMessageDecoder(mapper),
                new GatewayErrorHandler(mapper), mapper);
            WebSocketSession webSocket = mock(WebSocketSession.class);
            when(webSocket.getId()).thenReturn("heartbeat-integration");
            when(webSocket.isOpen()).thenReturn(true);
            try {
                gateway.onOpen(webSocket);
                Socket accepted = listener.accept();
                Set<Socket> clients = ConcurrentHashMap.newKeySet();
                clients.add(accepted);
                var sessions = new ClientSessionManager();
                var rooms = new AuctionRoomManager();
                var handler = workers.submit(new ClientHandler(accepted, clients, observingDecoder,
                    encoder, mock(CommandDispatcher.class), sessions, rooms, 200, 1000));
                try {
                    assertTrue(pongs.await(5, TimeUnit.SECONDS));
                    assertEquals(1, sessions.size());
                    verify(webSocket, never()).sendMessage(any());
                } finally {
                    gateway.onClose(webSocket);
                    accepted.close();
                    handler.get(3, TimeUnit.SECONDS);
                }
                assertEquals(0, sessions.size());
                assertTrue(clients.isEmpty());
            } finally {
                gateway.shutdown();
            }
        }
    }

    private JsonNode pong(String id) {
        var result = mapper.createObjectNode().put("type", "REQUEST").put("requestId", id).put("command", "PONG");
        result.putObject("payload");
        return result;
    }

    private class Link implements AutoCloseable {
        final Set<Socket> clients = ConcurrentHashMap.newKeySet();
        final ClientSessionManager sessions = new ClientSessionManager();
        final AuctionRoomManager rooms = new AuctionRoomManager();
        final Socket client;
        final Socket accepted;
        final DataInputStream input;
        final DataOutputStream output;
        final ExecutorService workers = Executors.newVirtualThreadPerTaskExecutor();
        final Future<?> worker;

        Link() throws Exception {
            try (ServerSocket listener = new ServerSocket(0, 50, InetAddress.getLoopbackAddress())) {
                client = new Socket(listener.getInetAddress(), listener.getLocalPort());
                accepted = listener.accept();
            }
            client.setSoTimeout(3000);
            clients.add(accepted);
            input = new DataInputStream(client.getInputStream());
            output = new DataOutputStream(client.getOutputStream());
            CommandDispatcher dispatcher = mock(CommandDispatcher.class);
            when(dispatcher.dispatch(any(), any())).thenAnswer(call -> mapper.createObjectNode()
                .put("type", "RESPONSE").put("requestId", "user-ping").put("status", "OK"));
            worker = workers.submit(new ClientHandler(accepted, clients, decoder, encoder,
                dispatcher, sessions, rooms, 400, 800));
        }

        @Override
        public void close() throws Exception {
            client.close();
            accepted.close();
            worker.get(3, TimeUnit.SECONDS);
            workers.shutdownNow();
            assertTrue(workers.awaitTermination(3, TimeUnit.SECONDS));
        }
    }
}
