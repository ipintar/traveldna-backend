package com.traveldna.backend.configuration;

import com.traveldna.backend.service.TripSocketHandler;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;

@Configuration
@EnableWebSocket
@EnableScheduling
@RequiredArgsConstructor
public class TripSocketConfiguration implements WebSocketConfigurer {
    private final TripSocketHandler handler;

    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        registry.addHandler(handler, "/api/trips/{id}/events").addInterceptors(handler);
        // The extra segment avoids matching the REST /api/notifications/{id} route.
        registry.addHandler(handler, "/api/notifications/live/events").addInterceptors(handler);
    }
}
