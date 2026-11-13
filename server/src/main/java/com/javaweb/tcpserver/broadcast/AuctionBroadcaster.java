package com.javaweb.tcpserver.broadcast;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.javaweb.tcpserver.event.AuctionEvent;
import com.javaweb.tcpserver.protocol.MessageEncoder;
import com.javaweb.tcpserver.room.AuctionRoomManager;
import com.javaweb.tcpserver.session.ClientSession;
import java.io.IOException;
import java.util.Objects;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@Slf4j
public class AuctionBroadcaster {
    private final AuctionRoomManager roomManager;
    private final ObjectMapper objectMapper;
    private final MessageEncoder messageEncoder;

    // The transaction listener will call this after the business transaction commits.
    public void broadcast(AuctionEvent event) {
        Objects.requireNonNull(event, "event must not be null");
        Set<ClientSession> members = roomManager.getMembers(event.getAuctionId());
        if (members.isEmpty()) {
            return;
        }

        ObjectNode message = objectMapper.createObjectNode();
        message.put("type", "EVENT");
        message.put("eventType", event.getEventType().name());
        message.put("auctionId", event.getAuctionId());
        message.put("occurredAt", event.getOccurredAt().toString());
        message.set("payload", objectMapper.valueToTree(event.getData()));

        // getMembers returns a snapshot; network writes happen outside the room lock.
        for (ClientSession session : members) {
            if (!session.isAuthenticated()
                    || (!session.hasRole("ROLE_USER") && !session.hasRole("ROLE_ADMIN"))) {
                roomManager.leaveAll(session);
                continue;
            }

            try {
                messageEncoder.encode(session.getOutputStream(), message);
            } catch (IOException e) {
                log.debug("Could not send event {} for auction {} to session {}: {}",
                        event.getEventType(), event.getAuctionId(), session.getSessionId(), e.getMessage());
                closeFailedSession(session);
            }
        }
    }

    private void closeFailedSession(ClientSession session) {
        try {
            session.close();
        } catch (IOException e) {
            log.debug("Could not close TCP session {}: {}", session.getSessionId(), e.getMessage());
        } finally {
            roomManager.leaveAll(session);
        }
        // Closing the socket unblocks its handler, which removes the session from the registry.
    }
}
