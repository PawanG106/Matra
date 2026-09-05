package com.matra.dashboard;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.matra.profile.UserProfile;
import com.matra.profile.UserProfileRepository;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;

@Service
public class DashboardService {

    private static final String CACHE_KEY_PREFIX = "matra:daily-macros:";
    private static final Duration CACHE_TTL = Duration.ofMinutes(15);

    private static final String CONSUMED_MACROS_SQL = """
            SELECT COALESCE(SUM(total_calories), 0),
                   COALESCE(SUM(total_protein_g), 0),
                   COALESCE(SUM(total_carbs_g), 0),
                   COALESCE(SUM(total_fats_g), 0)
            FROM meal_logs
            WHERE user_id = ? AND cooked_at >= ? AND cooked_at < ?
            """;

    private final UserProfileRepository userProfileRepository;
    private final JdbcTemplate jdbcTemplate;
    private final StringRedisTemplate stringRedisTemplate;
    private final ObjectMapper objectMapper;

    public DashboardService(
            UserProfileRepository userProfileRepository,
            JdbcTemplate jdbcTemplate,
            StringRedisTemplate stringRedisTemplate,
            ObjectMapper objectMapper
    ) {
        this.userProfileRepository = userProfileRepository;
        this.jdbcTemplate = jdbcTemplate;
        this.stringRedisTemplate = stringRedisTemplate;
        this.objectMapper = objectMapper;
    }

    public DashboardSummaryResponse getSummary(UUID userId) {
        LocalDate today = LocalDate.now();
        String todayStr = today.toString();
        String cacheKey = CACHE_KEY_PREFIX + userId + ":" + todayStr;

        String cached = stringRedisTemplate.opsForValue().get(cacheKey);
        if (cached != null) {
            try {
                return objectMapper.readValue(cached, DashboardSummaryResponse.class);
            } catch (JsonProcessingException ignored) {
                // Fall through and recompute if cached payload cannot be parsed
            }
        }

        UserProfile profile = userProfileRepository.findById(userId).orElse(null);
        if (profile == null) {
            MacroBreakdown zero = MacroBreakdown.zero();
            return new DashboardSummaryResponse(todayStr, false, zero, zero, zero, zero, false);
        }

        MacroBreakdown target = new MacroBreakdown(
                profile.getDailyCalories(),
                profile.getDailyProteinG(),
                profile.getDailyCarbsG(),
                profile.getDailyFatsG()
        );

        ZoneId zone = ZoneId.systemDefault();
        Instant startOfToday = today.atStartOfDay(zone).toInstant();
        Instant startOfTomorrow = today.plusDays(1).atStartOfDay(zone).toInstant();

        MacroBreakdown consumed = jdbcTemplate.queryForObject(
                CONSUMED_MACROS_SQL,
                (rs, rowNum) -> new MacroBreakdown(
                        rs.getInt(1),
                        rs.getBigDecimal(2),
                        rs.getBigDecimal(3),
                        rs.getBigDecimal(4)
                ),
                userId,
                Timestamp.from(startOfToday),
                Timestamp.from(startOfTomorrow)
        );
        if (consumed == null) {
            consumed = MacroBreakdown.zero();
        }

        MacroBreakdown remaining = new MacroBreakdown(
                Math.max(0, target.calories() - consumed.calories()),
                maxZero(target.proteinG().subtract(consumed.proteinG())),
                maxZero(target.carbsG().subtract(consumed.carbsG())),
                maxZero(target.fatsG().subtract(consumed.fatsG()))
        );

        MacroBreakdown overflow = new MacroBreakdown(
                Math.max(0, consumed.calories() - target.calories()),
                maxZero(consumed.proteinG().subtract(target.proteinG())),
                maxZero(consumed.carbsG().subtract(target.carbsG())),
                maxZero(consumed.fatsG().subtract(target.fatsG()))
        );

        boolean isOverCalories = consumed.calories() > target.calories();

        DashboardSummaryResponse response = new DashboardSummaryResponse(
                todayStr,
                true,
                target,
                consumed,
                remaining,
                overflow,
                isOverCalories
        );

        try {
            stringRedisTemplate.opsForValue().set(cacheKey, objectMapper.writeValueAsString(response), CACHE_TTL);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Failed to serialize dashboard summary", e);
        }

        return response;
    }

    private BigDecimal maxZero(BigDecimal value) {
        return value.compareTo(BigDecimal.ZERO) > 0 ? value : BigDecimal.ZERO;
    }
}
