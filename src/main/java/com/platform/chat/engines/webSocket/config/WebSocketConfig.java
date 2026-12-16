package com.platform.chat.engines.webSocket.config;

import com.platform.auth.config.CorsProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.util.StringUtils;
import org.springframework.context.annotation.Configuration;
import org.springframework.messaging.simp.config.ChannelRegistration;
import org.springframework.messaging.simp.config.MessageBrokerRegistry;
import org.springframework.web.socket.config.annotation.*;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

@Configuration
@EnableWebSocketMessageBroker
@EnableConfigurationProperties(StompRelayProperties.class)
@RequiredArgsConstructor
public class WebSocketConfig implements WebSocketMessageBrokerConfigurer {
    private final JwtChannelInterceptor jwtChannelInterceptor;
    private final RoomDeliveryInterceptor roomDeliveryInterceptor;
    private final CorsProperties corsProperties;
    private final StompRelayProperties relay;

    @Override
    public void configureMessageBroker(MessageBrokerRegistry registry) {
        if (relay.enabled()) {
            if (!StringUtils.hasText(relay.username()) || !StringUtils.hasText(relay.password())) {
                throw new IllegalStateException("STOMP relay credentials are required");
            }
            registry.enableStompBrokerRelay("/topic", "/exchange")
                    .setRelayHost(relay.host())
                    .setRelayPort(relay.port())
                    .setVirtualHost(relay.virtualHost())
                    .setClientLogin(relay.username())
                    .setClientPasscode(relay.password())
                    .setSystemLogin(relay.username())
                    .setSystemPasscode(relay.password())
                    .setUserDestinationBroadcast("/topic/_internal.unresolved-user")
                    .setUserRegistryBroadcast("/topic/_internal.user-registry");
        } else {
            registry.enableSimpleBroker("/topic", "/exchange")
                    .setHeartbeatValue(new long[]{10_000, 10_000})
                    .setTaskScheduler(heartbeatScheduler());
        }
        registry.setPreservePublishOrder(true);
        registry.setApplicationDestinationPrefixes("/app");
        registry.setUserDestinationPrefix("/user");
    }

    @Override
    public void registerStompEndpoints(StompEndpointRegistry registry) {
        registry
                .addEndpoint("/ws")           // endpoint к которому подключается клиент
                .setAllowedOriginPatterns(corsProperties.getAllowedOrigins().toArray(String[]::new));
    }

    @Override
    public void configureClientInboundChannel(ChannelRegistration registration) {
        registration.interceptors(jwtChannelInterceptor);
    }

    @Override
    public void configureClientOutboundChannel(ChannelRegistration registration) {
        registration.interceptors(roomDeliveryInterceptor);
    }

    private TaskScheduler heartbeatScheduler() {
        ThreadPoolTaskScheduler scheduler = new ThreadPoolTaskScheduler();
        scheduler.setPoolSize(1);
        scheduler.setThreadNamePrefix("ws-heartbeat-");
        scheduler.initialize();
        return scheduler;
    }
}
