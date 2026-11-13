package com.javaweb.tcpserver.protocol;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.DataInputStream;
import java.io.IOException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class MessageDecoder {
    public static final int MAX_FRAME_SIZE = 65_536;

    private final ObjectMapper objectMapper;

    /**
     * Reads one TCP frame: a 4-byte big-endian length followed by a JSON UTF-8 payload.
     */
    public JsonNode decode(DataInputStream input) throws IOException {
        int payloadLength = input.readInt();

        if (payloadLength <= 0 || payloadLength > MAX_FRAME_SIZE) {
            throw new IOException("FRAME_TOO_LARGE_OR_INVALID");
        }

        byte[] payload = new byte[payloadLength];
        input.readFully(payload);

        try {
            JsonNode message = objectMapper.readTree(payload);
            if (message == null || !message.isObject()) {
                throw new IOException("INVALID_MESSAGE");
            }
            return message;
        } catch (JsonProcessingException e) {
            throw new IOException("INVALID_MESSAGE", e);
        }
    }
}
