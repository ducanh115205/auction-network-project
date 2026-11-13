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
import java.util.Set;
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

    @Override
    public void run() {
        String remoteAddress = String.valueOf(socket.getRemoteSocketAddress());
        ClientSession session = new ClientSession(socket);

        try {
            sessionManager.register(session);
            DataInputStream input = new DataInputStream(socket.getInputStream());
            DataOutputStream output = session.getOutputStream();

            while (!socket.isClosed()) {
                JsonNode request = messageDecoder.decode(input);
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
