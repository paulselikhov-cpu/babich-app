package com.platform.chat.engines.webSocket.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties("babich.realtime.relay")
record StompRelayProperties(
        boolean enabled,
        @DefaultValue("localhost") String host,
        @DefaultValue("61613") int port,
        @DefaultValue("/") String virtualHost,
        String username,
        String password
) {}
