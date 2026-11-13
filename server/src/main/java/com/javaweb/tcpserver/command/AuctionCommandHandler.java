package com.javaweb.tcpserver.command;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.javaweb.model.request.BidRequest;
import com.javaweb.model.response.AuctionResponse;
import com.javaweb.service.AuctionService;
import com.javaweb.tcpserver.room.AuctionRoomManager;
import com.javaweb.tcpserver.session.ClientSession;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class AuctionCommandHandler {
    private final AuctionService auctionService;
    private final AuctionRoomManager roomManager;
    private final ObjectMapper objectMapper;

    public JsonNode join(ClientSession session, JsonNode payload) {
        long auctionId = readAuctionId(payload);
        // Subscribe before reading so updates during the snapshot query are not missed.
        boolean added = roomManager.joinRoom(auctionId, session);
        try {
            // The room lock is released before calling the service/database.
            AuctionResponse snapshot = auctionService.getAuctionById(auctionId);
            if (snapshot == null) {
                throw new IllegalStateException("Auction service returned no snapshot");
            }

            ObjectNode result = objectMapper.createObjectNode();
            result.put("auctionId", auctionId);
            try {
                result.set("snapshot", objectMapper.valueToTree(snapshot));
            } catch (IllegalArgumentException e) {
                throw new IllegalStateException("Could not serialize auction snapshot", e);
            }
            return result;
        } catch (RuntimeException e) {
            // Undo only a membership created by this request; preserve earlier JOINs.
            if (added) {
                roomManager.leaveRoom(auctionId, session);
            }
            throw e;
        }
    }

    public JsonNode leave(ClientSession session, JsonNode payload) {
        long auctionId = readAuctionId(payload);
        roomManager.leaveRoom(auctionId, session);

        ObjectNode result = objectMapper.createObjectNode();
        result.put("auctionId", auctionId);
        return result;
    }

    public JsonNode placeBid(ClientSession session, JsonNode payload, String requestId) {
        long auctionId = readAuctionId(payload);
        JsonNode amount = payload.path("amount");
        if (!amount.isIntegralNumber() || !amount.canConvertToLong() || amount.longValue() <= 0) {
            throw new IllegalArgumentException("amount must be a positive integer within Long range");
        }
        UUID bidRequestId;
        try {
            bidRequestId = UUID.fromString(requestId);
            // UUID.fromString chấp nhận một số chuỗi rút gọn; protocol dùng dạng đầy đủ.
            if (!bidRequestId.toString().equalsIgnoreCase(requestId)) {
                throw new IllegalArgumentException();
            }
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("PLACE_BID requestId must be a UUID in canonical form", e);
        }

        BidRequest bidRequest = new BidRequest(amount.longValue(), bidRequestId);
        String message = auctionService.placeBid(auctionId, session.getUserId(), bidRequest);
        ObjectNode result = objectMapper.createObjectNode();
        result.put("auctionId", auctionId);
        result.put("message", message);
        return result;
    }

    private long readAuctionId(JsonNode payload) {
        JsonNode auctionId = payload.path("auctionId");
        if (!auctionId.isIntegralNumber() || !auctionId.canConvertToLong()
                || auctionId.longValue() <= 0) {
            throw new IllegalArgumentException("auctionId must be a positive integer within Long range");
        }
        return auctionId.longValue();
    }
}
