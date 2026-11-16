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

    public MessageRouter(
        MessageHandler responseHandler,
        MessageHandler eventHandler
    ) {
        this.responseHandler =
            Objects.requireNonNull(responseHandler, "responseHandler");
        this.eventHandler =
            Objects.requireNonNull(eventHandler, "eventHandler");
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

        } else {
            throw new IOException("Loại thông điệp không hợp lệ: " + type);
        }
    }
}
