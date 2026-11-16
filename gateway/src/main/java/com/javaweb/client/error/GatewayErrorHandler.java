package com.javaweb.client.error;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.springframework.stereotype.Component;

@Component
public class GatewayErrorHandler {
    private final ObjectMapper objectMapper;

    public GatewayErrorHandler(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public ObjectNode createError(String requestId, String code, String message) {
        if (code == null || code.isBlank()) {
            throw new IllegalArgumentException("Mã lỗi không được để trống");
        }

        if (message == null || message.isBlank()) {
            throw new IllegalArgumentException("Thông báo lỗi không được để trống");
        }

        ObjectNode response = objectMapper.createObjectNode();
        response.put("type", "RESPONSE");

        // Request không có ID hợp lệ thì trả requestId: null.
        if (requestId == null) {
            response.putNull("requestId");
        } else {
            response.put("requestId", requestId);
        }

        response.put("status", "ERROR");

        ObjectNode error = response.putObject("error");
        error.put("code", code);
        error.put("message", message);

        return response;
    }
}
