package com.matra;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
class MatraFoundationTest {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private StringRedisTemplate stringRedisTemplate;

    @Test
    void flywaySchemaPgvectorAndIndexesAreInitialized() {
        List<String> extensions = jdbcTemplate.queryForList(
                "SELECT extname FROM pg_extension WHERE extname IN ('vector', 'pgcrypto')",
                String.class
        );
        assertThat(extensions).containsExactlyInAnyOrder("vector", "pgcrypto");

        List<String> tables = jdbcTemplate.queryForList(
                "SELECT tablename FROM pg_tables WHERE schemaname = 'public'",
                String.class
        );
        assertThat(tables).contains(
                "users",
                "user_profiles",
                "weight_logs",
                "ingredient_catalog",
                "inventory_batches",
                "meal_logs",
                "meal_log_items",
                "grocery_items"
        );

        List<String> indexes = jdbcTemplate.queryForList(
                "SELECT indexname FROM pg_indexes WHERE schemaname = 'public'",
                String.class
        );
        assertThat(indexes).contains("idx_batches_fifo_active", "idx_catalog_embedding", "idx_weight_logs_user_time");
    }

    @Test
    void redisConnectionAndReadWriteWork() {
        String key = "matra:test:foundation-ping";
        stringRedisTemplate.opsForValue().set(key, "ok", Duration.ofSeconds(15));
        String value = stringRedisTemplate.opsForValue().get(key);
        assertThat(value).isEqualTo("ok");
        stringRedisTemplate.delete(key);
    }
}
