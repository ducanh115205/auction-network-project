package com.javaweb.client.session;

import org.springframework.web.socket.WebSocketSession;

import java.util.Objects;

public class GatewaySession {
    private final WebSocketSession webSocketSession;
    private boolean authenticated;

    public GatewaySession(WebSocketSession webSocketSession) {
        this.webSocketSession = Objects.requireNonNull(webSocketSession, "webSocketSession");
    }

    public String getId() {
        return webSocketSession.getId();
    }

    public WebSocketSession getWebSocketSession() {
        return webSocketSession;
    }

    public synchronized boolean isAuthenticated() {
        return authenticated;
    }

    // Gọi sau khi nhận AUTH OK cho đúng requestId đang chờ.
    public synchronized void markAuthenticated() {
        authenticated = true;
    }

    public synchronized void clearAuthentication() {
        authenticated = false;
    }
}
