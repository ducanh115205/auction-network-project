package com.javaweb.client.connection;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.javaweb.client.error.GatewayErrorHandler;
import com.javaweb.client.protocol.TcpMessageEncoder;
import com.javaweb.client.routing.PendingRequestManager;
import com.javaweb.client.session.GatewaySession;

import java.io.IOException;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

final class GatewayRequestHandler {
    private final GatewaySession session;
    private final PendingRequestManager pending;
    private final ObjectMapper objectMapper;
    private final GatewayErrorHandler errorHandler;
    private final BooleanSupplier isCurrent;
    private final Consumer<JsonNode> sendTcp;
    private final Consumer<JsonNode> sendWebSocket;

    private String authRequestId;

    GatewayRequestHandler(
        GatewaySession session,
        PendingRequestManager pending,
        ObjectMapper objectMapper,
        GatewayErrorHandler errorHandler,
        BooleanSupplier isCurrent,
        Consumer<JsonNode> sendTcp,
        Consumer<JsonNode> sendWebSocket
    ) {
        this.session = session;
        this.pending = pending;
        this.objectMapper = objectMapper;
        this.errorHandler = errorHandler;
        this.isCurrent = isCurrent;
        this.sendTcp = sendTcp;
        this.sendWebSocket = sendWebSocket;
    }

    void handle(String text) {
        JsonNode request;
        try {
            request = objectMapper.reader()
                .with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                .readTree(text);

            // Kiểm tra số byte sẽ gửi trước khi đăng ký request đang chờ.
            if (objectMapper.writeValueAsBytes(request).length > TcpMessageEncoder.MAX_PAYLOAD_SIZE) {
                sendWebSocket.accept(errorHandler.createError(
                    readRequestId(request),
                    "INVALID_MESSAGE",
                    "Thông điệp vượt quá 65.536 byte"
                ));
                return;
            }
        } catch (IOException e) {
            sendWebSocket.accept(errorHandler.createError(
                null, "INVALID_MESSAGE", "JSON không hợp lệ"
            ));
            return;
        }

        JsonNode rejection;
        synchronized (session) {
            if (!isCurrent.getAsBoolean()) {
                return;
            }
            rejection = validateAndRegister(request);
        }

        if (rejection != null) {
            sendWebSocket.accept(rejection);
            return;
        }

        // Đăng ký ID trước khi gửi để ghép được cả phản hồi đến ngay.
        sendTcp.accept(request);
    }

    void handleResponse(JsonNode response) throws IOException {
        String requestId = readRequestId(response);
        if (requestId == null) {
            throw new IOException("Response không có requestId hợp lệ");
        }

        synchronized (session) {
            if (!isCurrent.getAsBoolean() || !pending.complete(requestId)) {
                return;
            }

            if (requestId.equals(authRequestId)) {
                authRequestId = null;

                if ("OK".equals(response.path("status").asText())) {
                    session.markAuthenticated();
                }
            }
        }

        sendWebSocket.accept(response);
    }

    private JsonNode validateAndRegister(JsonNode request) {
        String requestId = readRequestId(request);
        String command = request == null ? null : request.path("command").textValue();
        boolean auth = "AUTH".equals(command);

        // Kiểm tra cấu trúc AUTH trước khi thay đổi cờ xác thực.
        if (requestId == null || !"REQUEST".equals(request.path("type").asText())
            || command == null || command.isBlank()
            || (auth && !request.path("payload").isObject())) {
            return errorHandler.createError(requestId, "INVALID_MESSAGE", "Request không hợp lệ");
        }

        if (auth && authRequestId != null) {
            return errorHandler.createError(requestId, "CONFLICT", "Đang chờ kết quả AUTH");
        }

        if (!auth && !"PING".equals(command) && !session.isAuthenticated()) {
            return errorHandler.createError(requestId, "UNAUTHORIZED", "Cần AUTH thành công trước");
        }

        if (!pending.register(requestId)) {
            return errorHandler.createError(requestId, "CONFLICT", "requestId đang được sử dụng");
        }

        if (auth) {
            authRequestId = requestId;
            session.clearAuthentication();
        }

        return null;
    }

    private static String readRequestId(JsonNode message) {
        if (message == null || !message.isObject()) {
            return null;
        }

        String id = message.path("requestId").textValue();
        return id == null || id.isBlank() ? null : id;
    }
}
