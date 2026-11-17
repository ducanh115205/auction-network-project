package com.javaweb.tcpserver.core;

import com.javaweb.tcpserver.protocol.MessageDecoder;
import com.javaweb.tcpserver.protocol.MessageEncoder;
import com.javaweb.tcpserver.command.CommandDispatcher;
import com.javaweb.tcpserver.room.AuctionRoomManager;
import com.javaweb.tcpserver.session.ClientSessionManager;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class TcpAuctionServer  {
    private final String host;
    private final int port;
    private final int idleTimeoutMillis;
    private final int pongTimeoutMillis;
    private final MessageDecoder messageDecoder;
    private final MessageEncoder messageEncoder;
    private final CommandDispatcher commandDispatcher;
    private final ClientSessionManager sessionManager;
    private final AuctionRoomManager roomManager;
    private ServerSocket serverSocket;
    private ExecutorService executor;
    private Thread thread;
    private final Set<Socket> clients = ConcurrentHashMap.newKeySet();


    public TcpAuctionServer(
        @Value("${tcp.server.host}") String host,
        @Value("${tcp.server.port}") int port,
        @Value("${tcp.server.idle-timeout-ms:600000}") int idleTimeoutMillis,
        @Value("${tcp.server.pong-timeout-ms:10000}") int pongTimeoutMillis,
        MessageDecoder messageDecoder,
        MessageEncoder messageEncoder,
        CommandDispatcher commandDispatcher,
        ClientSessionManager sessionManager,
        AuctionRoomManager roomManager
    ) {
        this.host = host;
        this.port = port;
        if (idleTimeoutMillis <= 0 || pongTimeoutMillis <= 0) {
            throw new IllegalArgumentException("TCP timeouts must be positive");
        }
        this.idleTimeoutMillis = idleTimeoutMillis;
        this.pongTimeoutMillis = pongTimeoutMillis;
        this.messageDecoder = messageDecoder;
        this.messageEncoder = messageEncoder;
        this.commandDispatcher = commandDispatcher;
        this.sessionManager = sessionManager;
        this.roomManager = roomManager;
    }

    @PostConstruct
    public void start() throws IOException {
        try {
            // 1. Tạo ServerSocket
            serverSocket = new ServerSocket();
            // 2. Gắn host và port
            serverSocket.bind(new InetSocketAddress(host, port));
            // 3. Tạo Executor sử dụng Virtual Threads
            executor = Executors.newVirtualThreadPerTaskExecutor();
            // 4. Tạo ConnectionAcceptor
            ConnectionAcceptor acceptor =
                new ConnectionAcceptor(
                    serverSocket,
                    executor,
                    clients,
                    messageDecoder,
                    messageEncoder,
                    commandDispatcher,
                    sessionManager,
                    roomManager,
                    idleTimeoutMillis,
                    pongTimeoutMillis
                );
            // 5. Chạy Acceptor trên thread riêng
            thread = Thread.ofPlatform()
                .name("tcp-acceptor")
                .start(acceptor);
        } catch (IOException | RuntimeException e) {
            stop();
            throw e;
        }
    }

    @PreDestroy
    public void stop() throws IOException {
        // 1. Đóng cổng lắng nghe
        if (serverSocket != null) {
            try {
                serverSocket.close();
            } catch (IOException e) {
                System.err.println(e.getMessage());
            }
        }

        // 2. Đóng các Client đang kết nối
        for (Socket client : clients) {
            try {
                client.close();
            } catch (IOException e) {
                System.err.println(e.getMessage());
            }
        }
        clients.clear();

        // 3. Dừng Executor
        if (executor != null) {
            executor.shutdownNow();
        }

        // 4. Chờ thread tiếp nhận kết thúc
        if (thread != null) {
            try {
                thread.join(2000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }

    }

}
