package com.matra.health;

import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/health")
public class HealthController {

    private final JdbcTemplate jdbcTemplate;
    private final RedisConnectionFactory redisConnectionFactory;

    public HealthController(JdbcTemplate jdbcTemplate, RedisConnectionFactory redisConnectionFactory) {
        this.jdbcTemplate = jdbcTemplate;
        this.redisConnectionFactory = redisConnectionFactory;
    }

    @GetMapping
    public ResponseEntity<Map<String, Object>> health() {
        Integer pgResult = jdbcTemplate.queryForObject("SELECT 1", Integer.class);
        String redisPong;
        try (var connection = redisConnectionFactory.getConnection()) {
            redisPong = connection.ping();
        }

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("status", "UP");
        body.put("postgres", pgResult != null && pgResult == 1 ? "UP" : "DOWN");
        body.put("redis", "PONG".equalsIgnoreCase(redisPong) ? "UP" : "DOWN");
        return ResponseEntity.ok(body);
    }
}
