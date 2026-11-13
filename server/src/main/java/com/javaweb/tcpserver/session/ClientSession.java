package com.javaweb.tcpserver.session;

import java.io.DataOutputStream;
import java.io.IOException;
import java.net.Socket;
import java.net.SocketException;
import java.time.Instant;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;


@RequiredArgsConstructor
public final class ClientSession implements AutoCloseable {
    private final UUID sessionId = UUID.randomUUID();
    @NonNull
    private final Socket socket;
    private DataOutputStream outputStream;

    // Publish user identity, roles and expiry together to other threads.
    private volatile Authentication authentication;

    public void authenticate(Long userId, Set<String> roles, Instant expiresAt) {
        if (userId == null || userId <= 0) {
            throw new IllegalArgumentException("userId must be positive");
        }
        Objects.requireNonNull(roles, "roles must not be null");
        Objects.requireNonNull(expiresAt, "expiresAt must not be null");
        Set<String> verifiedRoles = Set.copyOf(roles);
        if (verifiedRoles.isEmpty() || verifiedRoles.stream().anyMatch(String::isBlank)) {
            throw new IllegalArgumentException("roles must contain non-empty role names");
        }
        if (!expiresAt.isAfter(Instant.now())) {
            throw new IllegalArgumentException("JWT has expired");
        }
        if (socket.isClosed()) {
            throw new IllegalStateException("TCP connection is closed");
        }

        authentication = new Authentication(userId, verifiedRoles, expiresAt);
    }

    public boolean isAuthenticated() {
        Authentication current = authentication;
        return current != null && !socket.isClosed()
                && current.expiresAt().isAfter(Instant.now());
    }

    public boolean hasRole(String role) {
        Authentication current = authentication;
        return current != null && !socket.isClosed()
                && current.expiresAt().isAfter(Instant.now())
                && current.roles().contains(role);
    }

    public UUID getSessionId() {
        return sessionId;
    }

    public Socket getSocket() {
        return socket;
    }

    // Response and broadcast writers must use this same stream so the encoder shares one lock.
    public synchronized DataOutputStream getOutputStream() throws IOException {
        if (socket.isClosed()) {
            throw new SocketException("TCP connection is closed");
        }
        if (outputStream == null) {
            outputStream = new DataOutputStream(socket.getOutputStream());
        }
        return outputStream;
    }

    public Long getUserId() {
        Authentication current = authentication;
        return current == null ? null : current.userId();
    }

    public Set<String> getRoles() {
        Authentication current = authentication;
        return current == null ? Set.of() : current.roles();
    }

    public Instant getExpiresAt() {
        Authentication current = authentication;
        return current == null ? null : current.expiresAt();
    }

    public void clearAuthentication() {
        authentication = null;
    }

    @Override
    public void close() throws IOException {
        clearAuthentication();
        socket.close();
    }

    private record Authentication(Long userId, Set<String> roles, Instant expiresAt) {
    }
}
