package com.javaweb.tcpserver.session;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import org.springframework.stereotype.Component;

@Component
public class ClientSessionManager {
    // One entry per TCP connection, including connections that have not sent AUTH.
    private final ConcurrentMap<UUID, ClientSession> sessions = new ConcurrentHashMap<>();

    public void register(ClientSession session) {
        Objects.requireNonNull(session, "session must not be null");
        if (sessions.putIfAbsent(session.getSessionId(), session) != null) {
            throw new IllegalStateException("Session is already registered");
        }
    }

    public Optional<ClientSession> findById(UUID sessionId) {
        return Optional.ofNullable(sessions.get(sessionId));
    }

    // Removing a registry entry does not close its socket; the handler owns cleanup.
    public void remove(UUID sessionId) {
        sessions.remove(sessionId);
    }

    public int size() {
        return sessions.size();
    }

    // A snapshot of references; callers cannot edit the registry through this list.
    public List<ClientSession> getAllSessions() {
        return List.copyOf(sessions.values());
    }
}
