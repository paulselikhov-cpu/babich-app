package com.platform.auth.service;

import io.jsonwebtoken.JwtException;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class JwtServiceTest {
    @Test
    void acceptsTokensAcrossNodesOfTheSameWorldAndRejectsThemAfterReset() {
        UUID originalWorld = UUID.randomUUID();
        AtomicReference<UUID> world = new AtomicReference<>(originalWorld);
        JdbcTemplate database = new JdbcTemplate() {
            @Override
            public <T> T queryForObject(String sql, Class<T> requiredType) {
                return requiredType.cast(world.get());
            }
        };

        JwtService.IssuedToken session = service(database).generateToken("joks");
        JwtService receiver = service(database);

        assertEquals(originalWorld.toString(), session.worldId());
        assertEquals("joks", receiver.extractUsername(session.token()));
        world.set(UUID.randomUUID());
        assertThrows(JwtException.class, () -> receiver.extractUsername(session.token()));
    }

    private JwtService service(JdbcTemplate database) {
        JwtService service = new JwtService(database);
        ReflectionTestUtils.setField(service, "secret", "test-only-jwt-key-long-enough-for-hs256");
        ReflectionTestUtils.setField(service, "expiration", 60_000L);
        return service;
    }
}
