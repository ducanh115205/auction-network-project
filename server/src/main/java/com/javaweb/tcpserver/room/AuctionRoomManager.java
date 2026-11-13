package com.javaweb.tcpserver.room;

import com.javaweb.tcpserver.session.ClientSession;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.springframework.stereotype.Component;

@Component
public class AuctionRoomManager {
    // auctionId -> các session đang theo dõi phiên đó.
    private final Map<Long, Set<ClientSession>> rooms = new HashMap<>();

    // Khóa chỉ bảo vệ membership; không đọc/ghi socket khi đang giữ khóa này.
    public synchronized boolean joinRoom(long auctionId, ClientSession session) {
        validateAuctionId(auctionId);
        Objects.requireNonNull(session, "session must not be null");
        if (session.getSocket().isClosed()) {
            throw new IllegalStateException("Cannot join a room with a closed connection");
        }

        Set<ClientSession> members = rooms.computeIfAbsent(auctionId, id -> new HashSet<>());
        return members.add(session); // JOIN lặp lại không tạo thành viên trùng.
    }

    public synchronized boolean leaveRoom(long auctionId, ClientSession session) {
        validateAuctionId(auctionId);
        Objects.requireNonNull(session, "session must not be null");
        Set<ClientSession> members = rooms.get(auctionId);
        if (members == null) {
            return false;
        }

        boolean removed = members.remove(session);
        if (members.isEmpty()) {
            rooms.remove(auctionId);
        }
        return removed;
    }

    public synchronized void leaveAll(ClientSession session) {
        Objects.requireNonNull(session, "session must not be null");
        for (Set<ClientSession> members : rooms.values()) {
            members.remove(session);
        }
        rooms.entrySet().removeIf(entry -> entry.getValue().isEmpty());
    }

    public synchronized Set<ClientSession> getMembers(long auctionId) {
        validateAuctionId(auctionId);
        Set<ClientSession> members = rooms.get(auctionId);
        return members == null ? Set.of() : Set.copyOf(members);
    }

    private void validateAuctionId(long auctionId) {
        if (auctionId <= 0) {
            throw new IllegalArgumentException("auctionId must be positive");
        }
    }
}
