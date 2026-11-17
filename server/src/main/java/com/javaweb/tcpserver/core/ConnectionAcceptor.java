package com.javaweb.tcpserver.core;

import com.javaweb.tcpserver.protocol.MessageDecoder;
import com.javaweb.tcpserver.protocol.MessageEncoder;
import com.javaweb.tcpserver.command.CommandDispatcher;
import com.javaweb.tcpserver.room.AuctionRoomManager;
import com.javaweb.tcpserver.session.ClientSessionManager;
import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;
import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
public class ConnectionAcceptor implements Runnable {
    private final ServerSocket serverSocket;
    private final ExecutorService executor;
    private final Set<Socket> clients;
    private final MessageDecoder messageDecoder;
    private final MessageEncoder messageEncoder;
    private final CommandDispatcher commandDispatcher;
    private final ClientSessionManager sessionManager;
    private final AuctionRoomManager roomManager;
    private final int idleTimeoutMillis;
    private final int pongTimeoutMillis;

    public ConnectionAcceptor(ServerSocket serverSocket, ExecutorService executor, Set<Socket> clients,
            MessageDecoder decoder, MessageEncoder encoder, CommandDispatcher dispatcher,
            ClientSessionManager sessions, AuctionRoomManager rooms) {
        this(serverSocket, executor, clients, decoder, encoder, dispatcher, sessions, rooms, 600_000, 10_000);
    }

    @Override
    public void run() {
        while (!serverSocket.isClosed()) {
            Socket client = null;

            try {
                client = serverSocket.accept();
                clients.add(client);

                ClientHandler handler = new ClientHandler(client, clients, messageDecoder,
                        messageEncoder, commandDispatcher, sessionManager, roomManager,
                        idleTimeoutMillis, pongTimeoutMillis);
                executor.execute(handler);

            } catch (RejectedExecutionException e) {
                closeClient(client);
                return; // executor đã shutdown, không nhận client mới nữa

            } catch (IOException e) {
                if (!serverSocket.isClosed()) {
                    // log lỗi accept ở đây
                }
                return;

            } catch (RuntimeException e) {
                closeClient(client);
                // log lỗi tạo/giao handler; acceptor vẫn có thể nhận client tiếp
            }
        }
    }

    private void closeClient(Socket client) {
        if (client == null) {
            return;
        }
        clients.remove(client);
        try {
            client.close();
        } catch (IOException e) {
            // log lỗi đóng socket
        }
    }
}
