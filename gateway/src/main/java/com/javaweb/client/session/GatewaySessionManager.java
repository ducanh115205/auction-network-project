package com.javaweb.client.session;

import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

@Component
public class GatewaySessionManager {
    // WebSocket session ID → thông tin phiên gateway.
    private final Map<String, GatewaySession> sessions =
        new ConcurrentHashMap<>();

    public boolean register(GatewaySession session) {
        Objects.requireNonNull(session, "session");

        // Không ghi đè nếu ID đã được đăng ký.
        return sessions.putIfAbsent(session.getId(), session) == null;
    }

    public GatewaySession get(String sessionId) {
        Objects.requireNonNull(sessionId, "sessionId");

        return sessions.get(sessionId);
    }

    public boolean remove(GatewaySession session) {
        Objects.requireNonNull(session, "session");

        // Chỉ xóa nếu phiên đang lưu đúng là phiên được truyền vào.
        return sessions.remove(session.getId(), session);
    }

    public Collection<GatewaySession> getAllSessions() {
        // Trả về bản sao để bên gọi không sửa trực tiếp map đang quản lý.
        return List.copyOf(sessions.values());
    }

    public int size() {
        return sessions.size();
    }
}
