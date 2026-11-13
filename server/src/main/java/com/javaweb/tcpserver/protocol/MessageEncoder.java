package com.javaweb.tcpserver.protocol;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.DataOutputStream;
import java.io.IOException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class MessageEncoder {
    private final ObjectMapper objectMapper;

    public void encode(DataOutputStream output, JsonNode message) throws IOException {
        if (message == null || !message.isObject()) {
            throw new IOException("INVALID_MESSAGE");
        }

        // Jackson serializes the JSON as UTF-8 bytes, matching MessageDecoder.
        byte[] payload = objectMapper.writeValueAsBytes(message);

        if (payload.length > MessageDecoder.MAX_FRAME_SIZE) {
            throw new IOException("FRAME_TOO_LARGE_OR_INVALID");
        }

        // Keep the length and payload together when response/event writers overlap.
        synchronized (output) {
            output.writeInt(payload.length);
            output.write(payload);
            output.flush();
        }
    }
}
