package com.matra.ratelimit;

import com.matra.meals.MealSlot;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.UUID;

/**
 * Environment-aware Redis rate limiter.
 * Disabled in {@code dev} (unlimited) and strictly enforced in {@code prod}.
 */
@Service
public class RateLimitService {

    public static final int PROD_DAILY_MEAL_LIMIT_PER_SLOT = 1;
    public static final int PROD_DAILY_GROCERY_LIMIT = 3;

    private static final String MEAL_KEY_PREFIX = "matra:ratelimit:meal:";
    private static final String GROCERY_KEY_PREFIX = "matra:ratelimit:grocery:";

    private final StringRedisTemplate stringRedisTemplate;
    private final boolean enabled;

    public RateLimitService(
            StringRedisTemplate stringRedisTemplate,
            @Value("${matra.ratelimit.enabled:false}") boolean enabled
    ) {
        this.stringRedisTemplate = stringRedisTemplate;
        this.enabled = enabled;
    }

    public boolean isEnabled() {
        return enabled;
    }

    /**
     * Enforces 1 meal generation per {@link MealSlot} per user per UTC day in {@code prod}.
     * No-op in {@code dev}.
     */
    public void consumeMealGenerationQuota(UUID userId, MealSlot mealSlot) {
        if (!enabled) {
            return;
        }
        String key = mealKey(userId, mealSlot);
        Long count = stringRedisTemplate.opsForValue().increment(key);
        if (count != null && count == 1L) {
            stringRedisTemplate.expire(key, ttlUntilEndOfDayUtc());
        }
        if (count != null && count > PROD_DAILY_MEAL_LIMIT_PER_SLOT) {
            throw new RateLimitExceededException(
                    "Daily limit reached: " + PROD_DAILY_MEAL_LIMIT_PER_SLOT + " "
                            + formatMealSlot(mealSlot) + " meal generation per day in production"
            );
        }
    }

    /**
     * Enforces 3 AI grocery list generations per user per UTC day in {@code prod}.
     * No-op in {@code dev}.
     */
    public void consumeGroceryGenerationQuota(UUID userId) {
        if (!enabled) {
            return;
        }
        String key = groceryKey(userId);
        Long count = stringRedisTemplate.opsForValue().increment(key);
        if (count != null && count == 1L) {
            stringRedisTemplate.expire(key, ttlUntilEndOfDayUtc());
        }
        if (count != null && count > PROD_DAILY_GROCERY_LIMIT) {
            throw new RateLimitExceededException(
                    "Daily limit reached: " + PROD_DAILY_GROCERY_LIMIT + " AI grocery lists per day"
            );
        }
    }

    /**
     * Returns remaining AI grocery generations for today UTC ({@code 0..3}) in {@code prod},
     * or {@code null} when rate limiting is disabled ({@code dev}).
     */
    public Integer getRemainingGroceryGenerations(UUID userId) {
        if (!enabled) {
            return null;
        }
        String raw = stringRedisTemplate.opsForValue().get(groceryKey(userId));
        int used = 0;
        if (StringUtils.hasText(raw)) {
            try {
                used = Integer.parseInt(raw.trim());
            } catch (NumberFormatException ignored) {
                used = 0;
            }
        }
        return Math.max(0, PROD_DAILY_GROCERY_LIMIT - used);
    }

    public static String mealKey(UUID userId, MealSlot mealSlot) {
        String date = LocalDate.now(ZoneOffset.UTC).format(DateTimeFormatter.ISO_LOCAL_DATE);
        return MEAL_KEY_PREFIX + userId + ":" + date + ":" + mealSlot.name();
    }

    public static String groceryKey(UUID userId) {
        String date = LocalDate.now(ZoneOffset.UTC).format(DateTimeFormatter.ISO_LOCAL_DATE);
        return GROCERY_KEY_PREFIX + userId + ":" + date;
    }

    private Duration ttlUntilEndOfDayUtc() {
        ZonedDateTime nowUtc = ZonedDateTime.now(ZoneOffset.UTC);
        ZonedDateTime endOfDayUtc = nowUtc.toLocalDate().plusDays(1).atStartOfDay(ZoneOffset.UTC);
        Duration ttl = Duration.between(nowUtc, endOfDayUtc);
        return ttl.toSeconds() < 1 ? Duration.ofSeconds(1) : ttl;
    }

    private String formatMealSlot(MealSlot slot) {
        return switch (slot) {
            case BREAKFAST -> "Breakfast";
            case LUNCH -> "Lunch";
            case DINNER -> "Dinner";
            case POST_WORKOUT -> "Post-Workout";
        };
    }
}
