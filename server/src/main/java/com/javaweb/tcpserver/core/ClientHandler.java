package com.javaweb.tcpserver.core;

import com.fasterxml.jackson.databind.JsonNode;
import com.javaweb.tcpserver.command.CommandDispatcher;
import com.javaweb.tcpserver.protocol.MessageDecoder;
import com.javaweb.tcpserver.protocol.MessageEncoder;
import com.javaweb.tcpserver.room.AuctionRoomManager;
import com.javaweb.tcpserver.session.ClientSession;
import com.javaweb.tcpserver.session.ClientSessionManager;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.net.Socket;
import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.util.Set;
import java.util.UUID;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@RequiredArgsConstructor
public class ClientHandler implements Runnable {
    private static final Logger logger = LoggerFactory.getLogger(ClientHandler.class);

    private final Socket socket;
    private final Set<Socket> clients;
    private final MessageDecoder messageDecoder;
    private final MessageEncoder messageEncoder;
    private final CommandDispatcher commandDispatcher;
    private final ClientSessionManager sessionManager;
    private final AuctionRoomManager roomManager;
    private final int idleTimeoutMillis;
    private final int pongTimeoutMillis;

    public ClientHandler(Socket socket, Set<Socket> clients, MessageDecoder decoder,
            MessageEncoder encoder, CommandDispatcher dispatcher,
            ClientSessionManager sessions, AuctionRoomManager rooms) {
        this(socket, clients, decoder, encoder, dispatcher, sessions, rooms, 600_000, 10_000);
    }

    @Override
    public void run() {
        String remoteAddress = String.valueOf(socket.getRemoteSocketAddress());
        ClientSession session = new ClientSession(socket);

        try {
            if (idleTimeoutMillis <= 0 || pongTimeoutMillis <= 0) {
                throw new IllegalArgumentException("TCP timeouts must be positive");
            }
            socket.setSoTimeout(idleTimeoutMillis);
            sessionManager.register(session);
            DataInputStream input = new DataInputStream(socket.getInputStream());
            DataOutputStream output = session.getOutputStream();

            String heartbeatId = null;
            while (!socket.isClosed()) {
                JsonNode request;
                try {
                    request = messageDecoder.decode(input);
                } catch (SocketTimeoutException e) {
                    if (heartbeatId != null) {
                        throw e;
                    }
                    heartbeatId = "hb-" + UUID.randomUUID();
                    ObjectNode ping = JsonNodeFactory.instance.objectNode();
                    ping.put("type", "REQUEST");
                    ping.put("requestId", heartbeatId);
                    ping.put("command", "PING");
                    ping.putObject("payload");
                    messageEncoder.encode(output, ping);
                    socket.setSoTimeout(pongTimeoutMillis);
                    continue;
                }
                if ("PONG".equals(request.path("command").asText())) {
                    if (heartbeatId == null || !heartbeatId.equals(request.path("requestId").asText())
                            || !"REQUEST".equals(request.path("type").asText())
                            || !request.path("payload").isObject()) {
                        throw new IOException("INVALID_PONG");
                    }
                    heartbeatId = null;
                    socket.setSoTimeout(idleTimeoutMillis);
                    continue; // PONG is a TCP control message, not a business request needing a response.
                }
                JsonNode response = commandDispatcher.dispatch(session, request);
                messageEncoder.encode(output, response);
            }

        } catch (EOFException e) {
            // EOF có thể xảy ra giữa hai frame hoặc khi client ngắt giữa frame.
            logger.debug("Client {} reached EOF while reading TCP frames", remoteAddress);
        } catch (SocketException e) {
            // Khi server shutdown, socket đã được đóng chủ động nên không cần log lỗi.
            if (!socket.isClosed()) {
                logger.debug("Client {} disconnected unexpectedly: {}", remoteAddress, e.getMessage());
            }

        } catch (IOException e) {
            if (!socket.isClosed()) {
                logger.debug("I/O error for client {}: {}", remoteAddress, e.getMessage());
            }

        } finally {
            closeSession(session);
            roomManager.leaveAll(session);
            sessionManager.remove(session.getSessionId());
            clients.remove(socket);
        }
    }

    private void closeSession(ClientSession session) {
        try {
            session.close();
        } catch (IOException e) {
            logger.debug("Could not close TCP session {}: {}", session.getSessionId(), e.getMessage());
        }
    }
}
