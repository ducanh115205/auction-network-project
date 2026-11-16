package com.javaweb.client.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class GatewayProperties {

    private final String tcpHost;
    private final int tcpPort;
    private final int connectTimeoutMillis;
    private final long requestTimeoutMillis;

    public GatewayProperties(
        @Value("${GATEWAY_TCP_HOST:127.0.0.1}") String tcpHost,
        @Value("${GATEWAY_TCP_PORT:${SERVER_PORT:5000}}") int tcpPort,
        @Value("${GATEWAY_TCP_CONNECT_TIMEOUT_MS:3000}") int connectTimeoutMillis,
        @Value("${GATEWAY_REQUEST_TIMEOUT_MS:10000}") long requestTimeoutMillis
    ) {
        if (tcpHost == null || tcpHost.isBlank()) {
            throw new IllegalArgumentException("TCP host không được để trống");
        }

        if (tcpPort < 1 || tcpPort > 65_535) {
            throw new IllegalArgumentException("TCP port không hợp lệ");
        }

        if (connectTimeoutMillis <= 0 || requestTimeoutMillis <= 0) {
            throw new IllegalArgumentException("Thời gian cấu hình phải lớn hơn 0");
        }

        this.tcpHost = tcpHost;
        this.tcpPort = tcpPort;
        this.connectTimeoutMillis = connectTimeoutMillis;
        this.requestTimeoutMillis = requestTimeoutMillis;
    }

    public String getTcpHost() {
        return tcpHost;
    }

    public int getTcpPort() {
        return tcpPort;
    }

    public int getConnectTimeoutMillis() {
        return connectTimeoutMillis;
    }

    public long getRequestTimeoutMillis() {
        return requestTimeoutMillis;
    }
}
