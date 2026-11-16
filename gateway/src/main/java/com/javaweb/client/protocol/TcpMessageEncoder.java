package com.javaweb.client.protocol;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;

import java.io.DataOutputStream;
import java.io.IOException;

@Component
public class TcpMessageEncoder {
    private static final int MAX_PAYLOAD_SIZE = 65_536;
    private final ObjectMapper objectMapper;
    public TcpMessageEncoder(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }
    public void encode(DataOutputStream output, JsonNode message)
        throws IOException {
        if (message == null || !message.isObject()) {
            throw new IOException("Thông điệp phải là JSON object");
        }
        byte[] payload = objectMapper.writeValueAsBytes(message);
        if (payload.length > MAX_PAYLOAD_SIZE) {
            throw new IOException("Thông điệp vượt quá 65.536 byte");
        }
        synchronized (output) {
            output.writeInt(payload.length);
            output.write(payload);
            output.flush();
        }
    }
}
