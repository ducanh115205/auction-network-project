package com.javaweb.client.config;

import com.javaweb.client.websocket.GatewayWebSocketHandler;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;

import java.util.Arrays;

@Configuration
@EnableWebSocket
public class WebSocketConfig implements WebSocketConfigurer {

    private final GatewayWebSocketHandler handler;
    private final String[] allowedOrigins;

    public WebSocketConfig(
        GatewayWebSocketHandler handler,
        @Value("${GATEWAY_ALLOWED_ORIGINS:http://localhost:5173,http://127.0.0.1:5173}")
        String allowedOrigins
    ) {
        this.handler = handler;

        // Các origin trong biến môi trường được ngăn cách bằng dấu phẩy.
        this.allowedOrigins = Arrays.stream(allowedOrigins.split(","))
            .map(String::trim)
            .filter(origin -> !origin.isEmpty())
            .toArray(String[]::new);

        if (this.allowedOrigins.length == 0) {
            throw new IllegalArgumentException("Danh sách origin không được để trống");
        }
    }

    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        // Gắn đường dẫn WebSocket với handler.
        registry.addHandler(handler, "/ws/auction")
            .setAllowedOrigins(allowedOrigins);
    }
}
