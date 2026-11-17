package com.javaweb.client.connection;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.javaweb.client.config.GatewayProperties;
import com.javaweb.client.error.GatewayErrorHandler;
import com.javaweb.client.protocol.TcpMessageDecoder;
import com.javaweb.client.protocol.TcpMessageEncoder;
import com.javaweb.client.routing.MessageRouter;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;

class GatewayHeartbeatTest {
    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void answersPingBeforeAuthAndKeepsBrowserRequestWithTheSameIdPending() throws Exception {
        TcpMessageEncoder encoder = new TcpMessageEncoder(mapper);
        TcpMessageDecoder decoder = new TcpMessageDecoder(mapper);
        try (ServerSocket server = new ServerSocket(0, 50, InetAddress.getLoopbackAddress())) {
            server.setSoTimeout(3000);
            var manager = new GatewayConnectionManager(
                new GatewayProperties(server.getInetAddress().getHostAddress(), server.getLocalPort(), 3000, 10000),
                encoder, decoder, new GatewayErrorHandler(mapper), mapper);
            WebSocketSession webSocket = mock(WebSocketSession.class);
            when(webSocket.getId()).thenReturn("browser-1");
            when(webSocket.isOpen()).thenReturn(true);
            List<JsonNode> forwarded = new CopyOnWriteArrayList<>();
            CountDownLatch delivered = new CountDownLatch(2);
            doAnswer(call -> {
                TextMessage text = call.getArgument(0);
                forwarded.add(mapper.readTree(text.getPayload()));
                delivered.countDown();
                return null;
            }).when(webSocket).sendMessage(any(TextMessage.class));
            try {
                manager.onOpen(webSocket);
                try (Socket peer = server.accept()) {
                    peer.setSoTimeout(3000);
                    DataInputStream input = new DataInputStream(peer.getInputStream());
                    DataOutputStream output = new DataOutputStream(peer.getOutputStream());
                    // Heartbeat works before AUTH and never reaches the browser.
                    encoder.encode(output, mapper.readTree(
                        "{\"type\":\"REQUEST\",\"requestId\":\"hb-1\",\"command\":\"PING\",\"payload\":{}}"));
                    assertEquals(pong("hb-1"), decoder.decode(input));
                    verify(webSocket, never()).sendMessage(any());

                    String auth = "{\"type\":\"REQUEST\",\"requestId\":\"shared-id\",\"command\":\"AUTH\",\"payload\":{\"token\":\"test-fixture\"}}";
                    manager.onMessage(webSocket, auth);
                    assertEquals(mapper.readTree(auth), decoder.decode(input));
                    encoder.encode(output, mapper.readTree(
                        "{\"type\":\"REQUEST\",\"requestId\":\"shared-id\",\"command\":\"PING\",\"payload\":{}}"));
                    assertEquals(pong("shared-id"), decoder.decode(input));

                    JsonNode authOk = mapper.readTree(
                        "{\"type\":\"RESPONSE\",\"requestId\":\"shared-id\",\"status\":\"OK\",\"payload\":{}}" );
                    JsonNode event = mapper.readTree(
                        "{\"type\":\"EVENT\",\"eventType\":\"BID_ACCEPTED\",\"auctionId\":101,\"payload\":{}}" );
                    encoder.encode(output, authOk);
                    encoder.encode(output, event);
                    assertTrue(delivered.await(3, TimeUnit.SECONDS));
                    assertEquals(List.of(authOk, event), forwarded);
                    verify(webSocket, never()).close(any());
                    manager.onClose(webSocket);
                    assertEquals(-1, input.read());
                }
            } finally {
                manager.shutdown();
            }
        }
    }

    @Test
    void rejectsMalformedPingsAndUnsupportedServerRequests() throws Exception {
        MessageRouter router = new MessageRouter(message -> fail("response"),
            message -> fail("event"), message -> fail("invalid ping must not be handled"));
        for (String json : List.of(
            "{\"type\":\"REQUEST\",\"command\":\"PING\",\"payload\":{}}",
            "{\"type\":\"REQUEST\",\"requestId\":\" \",\"command\":\"PING\",\"payload\":{}}",
            "{\"type\":\"REQUEST\",\"requestId\":\"h\",\"command\":\"PING\",\"payload\":[]}",
            "{\"type\":\"REQUEST\",\"requestId\":\"h\",\"command\":\"PLACE_BID\",\"payload\":{}}")) {
            JsonNode message = mapper.readTree(json);
            assertThrows(IOException.class, () -> router.route(message));
        }
    }

    private JsonNode pong(String requestId) {
        var message = mapper.createObjectNode().put("type", "REQUEST")
            .put("requestId", requestId).put("command", "PONG");
        message.putObject("payload");
        return message;
    }
}
