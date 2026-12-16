package com.platform.chat.engines.chatRoom.service;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Component
@RequiredArgsConstructor
public class WorldRealtimeRevisions {
    private final JdbcTemplate jdbc;

    public long current() {
        return jdbc.queryForObject("SELECT realtime_revision FROM world_instance WHERE id = 1", Long.class);
    }

    public long next() {
        return jdbc.queryForObject("""
                UPDATE world_instance SET realtime_revision = realtime_revision + 1
                WHERE id = 1 RETURNING realtime_revision
                """, Long.class);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public long nextCommitted() {
        return next();
    }
}
