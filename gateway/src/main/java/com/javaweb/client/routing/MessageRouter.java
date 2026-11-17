package com.javaweb.client.routing;

import com.fasterxml.jackson.databind.JsonNode;
import java.io.IOException;
import java.util.Objects;

public class MessageRouter {
    @FunctionalInterface
    public interface MessageHandler {
        void handle(JsonNode message) throws IOException;
    }

    private final MessageHandler responseHandler;
    private final MessageHandler eventHandler;
    private final MessageHandler pingHandler;

    public MessageRouter(
        MessageHandler responseHandler,
        MessageHandler eventHandler,
        MessageHandler pingHandler
    ) {
        this.responseHandler =
            Objects.requireNonNull(responseHandler, "responseHandler");
        this.eventHandler =
            Objects.requireNonNull(eventHandler, "eventHandler");
        this.pingHandler = Objects.requireNonNull(pingHandler, "pingHandler");
    }

    public void route(JsonNode message) throws IOException {
        if (message == null || !message.isObject()) {
            throw new IOException("Thông điệp phải là JSON object");
        }

        JsonNode typeNode = message.path("type");

        if (!typeNode.isTextual()) {
            throw new IOException("Thông điệp thiếu type hợp lệ");
        }

        String type = typeNode.textValue();

        if ("RESPONSE".equals(type)) {
            // Response được chuyển đến phần xử lý request đang chờ.
            responseHandler.handle(message);

        } else if ("EVENT".equals(type)) {
            // Event được chuyển đến phần xử lý sự kiện realtime.
            eventHandler.handle(message);

        } else if ("REQUEST".equals(type) && "PING".equals(message.path("command").asText())) {
            JsonNode requestId = message.path("requestId");
            if (!requestId.isTextual() || requestId.textValue().isBlank()
                    || !message.path("payload").isObject()) {
                throw new IOException("PING không đúng schema");
            }
            pingHandler.handle(message);
        } else {
            throw new IOException("Loại thông điệp không hợp lệ: " + type);
        }
    }
}
