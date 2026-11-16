package com.javaweb.client.session;

import com.javaweb.client.tcp.TcpAuctionClient;
import org.springframework.web.socket.WebSocketSession;

import java.util.Objects;
import java.util.concurrent.atomic.AtomicReference;

public class GatewaySession {
    private final WebSocketSession webSocketSession;
    private final AtomicReference<TcpAuctionClient> tcpClient =
        new AtomicReference<>();
    private boolean authenticated;

    public GatewaySession(WebSocketSession webSocketSession) {
        this.webSocketSession =
            Objects.requireNonNull(webSocketSession, "webSocketSession");
    }

    public String getId() {
        return webSocketSession.getId();
    }

    public WebSocketSession getWebSocketSession() {
        return webSocketSession;
    }

    public TcpAuctionClient getTcpClient() {
        return tcpClient.get();
    }

    // Chỉ gắn khi phiên chưa có kết nối TCP.
    public boolean attachTcpClient(TcpAuctionClient client) {
        return tcpClient.compareAndSet(
            null,
            Objects.requireNonNull(client, "client")
        );
    }

    public boolean detachTcpClient(TcpAuctionClient client) {
        return tcpClient.compareAndSet(
            Objects.requireNonNull(client, "client"),
            null
        );
    }

    // Sau AUTH OK, phiên chỉ ghi nhận trạng thái xác thực.
    public synchronized void setAuthenticated(String token) {
        if (token == null || token.isBlank()) {
            throw new IllegalArgumentException("Token không được để trống");
        }
        authenticated = true;
    }

    public synchronized boolean isAuthenticated() {
        return authenticated;
    }

    public synchronized void clearAuthentication() {
        authenticated = false;
    }
}
