package com.javaweb.client.websocket;

import com.javaweb.client.connection.GatewayConnectionManager;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.TextWebSocketHandler;

@Component
public class GatewayWebSocketHandler extends TextWebSocketHandler {
    private final GatewayConnectionManager connectionManager;
    public GatewayWebSocketHandler(GatewayConnectionManager connectionManager) {
        this.connectionManager = connectionManager;
    }

    @Override
    public void afterConnectionEstablished(WebSocketSession session)
        throws Exception {
        // Client vừa mở WebSocket.
        connectionManager.onOpen(session);
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message)
        throws Exception {
        // Chuyển nội dung JSON nhận được cho bộ quản lý kết nối.
        connectionManager.onMessage(session, message.getPayload());
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status)
        throws Exception {
        connectionManager.onClose(session);
    }

    @Override
    public void handleTransportError(WebSocketSession session, Throwable error)
        throws Exception {
        connectionManager.onError(session, error);
    }
}
