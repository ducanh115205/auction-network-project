package com.javaweb.client.connection;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.javaweb.client.config.GatewayProperties;
import com.javaweb.client.error.GatewayErrorHandler;
import com.javaweb.client.protocol.TcpMessageDecoder;
import com.javaweb.client.protocol.TcpMessageEncoder;
import com.javaweb.client.routing.MessageRouter;
import com.javaweb.client.routing.PendingRequestManager;
import com.javaweb.client.session.GatewaySession;
import com.javaweb.client.tcp.TcpAuctionClient;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;

import java.io.IOException;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

@Component
public class GatewayConnectionManager {
    private final GatewayProperties properties;
    private final TcpMessageEncoder encoder;
    private final TcpMessageDecoder decoder;
    private final GatewayErrorHandler errorHandler;
    private final ObjectMapper objectMapper;

    private final Map<String, Connection> connections = new ConcurrentHashMap<>();
    private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor();
    private final ExecutorService workers = Executors.newVirtualThreadPerTaskExecutor();

    public GatewayConnectionManager(
        GatewayProperties properties,
        TcpMessageEncoder encoder,
        TcpMessageDecoder decoder,
        GatewayErrorHandler errorHandler,
        ObjectMapper objectMapper
    ) {
        this.properties = properties;
        this.encoder = encoder;
        this.decoder = decoder;
        this.errorHandler = errorHandler;
        this.objectMapper = objectMapper;
    }

    @PostConstruct
    public void startTimeoutCheck() {
        scheduler.scheduleWithFixedDelay(this::checkTimeouts, 1, 1, TimeUnit.SECONDS);
    }

    public void onOpen(WebSocketSession webSocket) {
        Connection connection;
        try {
            connection = new Connection(webSocket);
        } catch (IOException | RuntimeException e) {
            closeWebSocket(webSocket, errorHandler.createError(
                null, "SERVER_UNAVAILABLE", "Không thể kết nối tới TCP Server"
            ));
            return;
        }

        if (connections.putIfAbsent(webSocket.getId(), connection) != null) {
            finishClose(connection, true, null);
            return;
        }

        // WebSocket có thể đã ngắt trong lúc kết nối TCP.
        if (!webSocket.isOpen()) {
            closeSession(connection, false, null);
            return;
        }

        try {
            workers.execute(() -> readTcpMessages(connection));
        } catch (RejectedExecutionException e) {
            closeSession(connection, true, null);
        }
    }

    public void onMessage(WebSocketSession webSocket, String text) {
        Connection connection = connections.get(webSocket.getId());
        if (connection != null) {
            connection.requestHandler.handle(text);
        }
    }

    public void onClose(WebSocketSession webSocket) {
        Connection connection = connections.get(webSocket.getId());
        if (connection != null) {
            closeSession(connection, false, null);
        }
    }

    public void onError(WebSocketSession webSocket, Throwable error) {
        Connection connection = connections.get(webSocket.getId());
        if (connection == null) {
            closeWebSocket(webSocket, null);
            return;
        }
        closeSession(connection, true, null);
    }

    private void sendToTcp(Connection connection, JsonNode request) {
        if (!isCurrent(connection)) {
            return;
        }

        try {
            connection.client.send(request);
        } catch (IOException | RuntimeException e) {
            closeAfterTcpLoss(connection);
        }
    }

    private void readTcpMessages(Connection connection) {
        try {
            while (isCurrent(connection)) {
                connection.router.route(connection.client.receive());
            }
        } catch (IOException | RuntimeException e) {
            closeAfterTcpLoss(connection);
        }
    }

    private void respondToPing(Connection connection, JsonNode ping) throws IOException {
        if (!isCurrent(connection)) {
            return;
        }
        // Heartbeat stays on TCP, outside browser requests and pending request tracking.
        ObjectNode pong = objectMapper.createObjectNode();
        pong.put("type", "REQUEST");
        pong.put("requestId", ping.path("requestId").textValue());
        pong.put("command", "PONG");
        pong.putObject("payload");
        connection.client.send(pong);
    }

    private void sendToWebSocket(Connection connection, JsonNode message) {
        if (!isCurrent(connection)) {
            return;
        }

        try {
            sendJson(connection.session.getWebSocketSession(), message);
        } catch (IOException | RuntimeException e) {
            closeSession(connection, true, null);
        }
    }

    private void checkTimeouts() {
        for (Connection connection : connections.values()) {
            String requestId;
            // Cùng khóa với handleResponse để timeout và phản hồi xử lý theo thứ tự.
            synchronized (connection.session) {
                requestId = connection.pending.findTimedOutRequestId();
                if (requestId == null || !connections.remove(connection.session.getId(), connection)) {
                    continue;
                }
            }

            JsonNode error = errorHandler.createError(
                requestId, "REQUEST_TIMEOUT", "Chưa xác định được kết quả của request"
            );

            // Đóng socket trên worker để lịch quét tiếp tục kiểm tra các phiên khác.
            try {
                workers.execute(() -> finishClose(connection, true, error));
            } catch (RejectedExecutionException e) {
                finishClose(connection, true, error);
            }
        }
    }

    private boolean isCurrent(Connection connection) {
        return connections.get(connection.session.getId()) == connection;
    }

    private void closeAfterTcpLoss(Connection connection) {
        closeSession(connection, true, errorHandler.createError(
            null, "CONNECTION_LOST", "Mất kết nối tới TCP Server"
        ));
    }

    private void closeSession(Connection connection, boolean closeWebSocket, JsonNode error) {
        synchronized (connection.session) {
            // Luồng gỡ được phiên khỏi map chịu trách nhiệm dọn kết nối.
            if (!connections.remove(connection.session.getId(), connection)) {
                return;
            }
        }
        finishClose(connection, closeWebSocket, error);
    }

    private void finishClose(Connection connection, boolean closeWebSocket, JsonNode error) {
        connection.pending.clear();
        try {
            connection.client.close();
        } catch (IOException | RuntimeException ignored) {
            // Tiếp tục dọn WebSocket nếu cần.
        }

        if (closeWebSocket) {
            closeWebSocket(connection.session.getWebSocketSession(), error);
        }
    }

    private void sendJson(WebSocketSession webSocket, JsonNode message) throws IOException {
        TextMessage text = new TextMessage(objectMapper.writeValueAsString(message));
        synchronized (webSocket) {
            if (!webSocket.isOpen()) {
                throw new IOException("WebSocket đã đóng");
            }
            webSocket.sendMessage(text);
        }
    }

    private void closeWebSocket(WebSocketSession webSocket, JsonNode error) {
        try {
            if (error != null) {
                sendJson(webSocket, error);
            }
        } catch (IOException | RuntimeException ignored) {
            // Client có thể đã ngắt trước khi nhận thông báo.
        }

        try {
            synchronized (webSocket) {
                if (webSocket.isOpen()) {
                    webSocket.close(CloseStatus.SERVER_ERROR);
                }
            }
        } catch (IOException | RuntimeException ignored) {
            // Kết nối có thể đã đóng ở phía client.
        }
    }

    @PreDestroy
    public void shutdown() {
        scheduler.shutdownNow();
        workers.shutdown();
        for (Connection connection : connections.values()) {
            closeSession(connection, true, null);
        }
    }

    private final class Connection {
        private final GatewaySession session;
        private final TcpAuctionClient client;
        private final PendingRequestManager pending;
        private final GatewayRequestHandler requestHandler;
        private final MessageRouter router;

        private Connection(WebSocketSession webSocket) throws IOException {
            session = new GatewaySession(webSocket);
            pending = new PendingRequestManager(properties.getRequestTimeoutMillis());
            requestHandler = new GatewayRequestHandler(
                session, pending, objectMapper, errorHandler,
                () -> isCurrent(this),
                request -> sendToTcp(this, request),
                message -> sendToWebSocket(this, message)
            );
            router = new MessageRouter(requestHandler::handleResponse,
                event -> sendToWebSocket(this, event), ping -> respondToPing(this, ping));

            client = new TcpAuctionClient(
                properties.getTcpHost(), properties.getTcpPort(),
                properties.getConnectTimeoutMillis(), encoder, decoder
            );
        }
    }
}
