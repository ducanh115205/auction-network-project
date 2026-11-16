package com.javaweb.client.protocol;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;

import java.io.DataInputStream;
import java.io.IOException;

@Component
public class TcpMessageDecoder {
    private static final int MAX_PAYLOAD_SIZE = 65_536;
    private final ObjectMapper objectMapper;

    public TcpMessageDecoder(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public JsonNode decode(DataInputStream input) throws IOException {
        // Đọc 4 byte đầu để biết số byte JSON cần nhận.
        int payloadLength = input.readInt();
        if (payloadLength <= 0 || payloadLength > MAX_PAYLOAD_SIZE) {
            throw new IOException("Độ dài frame không hợp lệ: " + payloadLength);
        }
        // TCP có thể chia nhỏ dữ liệu; readFully chờ đến khi đủ payloadLength byte.
        byte[] payload = new byte[payloadLength];
        input.readFully(payload);
        JsonNode message = objectMapper.readTree(payload);
        if (message == null || !message.isObject()) {
            throw new IOException("Thông điệp phải là JSON object");
        }
        return message;
    }
}
