package com.javaweb.client.routing;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;

public final class PendingRequestManager {
    private final long timeoutNanos;
    private final LinkedHashMap<String, Long> pending = new LinkedHashMap<>();

    public PendingRequestManager(long requestTimeoutMillis) {
        if (requestTimeoutMillis <= 0) {
            throw new IllegalArgumentException("Timeout phải lớn hơn 0");
        }
        timeoutNanos = TimeUnit.MILLISECONDS.toNanos(requestTimeoutMillis);
    }

    public synchronized boolean register(String requestId) {
        if (requestId == null || requestId.isBlank()) {
            throw new IllegalArgumentException("requestId không được để trống");
        }

        // Lưu thời điểm đăng ký và giữ nguyên request đang chờ nếu ID bị trùng.
        return pending.putIfAbsent(requestId, System.nanoTime()) == null;
    }

    public synchronized boolean complete(String requestId) {
        return pending.remove(requestId) != null;
    }

    public synchronized String findTimedOutRequestId() {
        // Các request có cùng thời gian chờ, nên kiểm tra request đăng ký sớm nhất.
        Map.Entry<String, Long> oldest = pending.firstEntry();
        if (oldest == null || System.nanoTime() - oldest.getValue() < timeoutNanos) {
            return null;
        }
        return oldest.getKey();
    }

    public synchronized void clear() {
        pending.clear();
    }
}
