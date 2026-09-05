package com.matra;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.matra.auth.RegisterRequest;
import com.matra.profile.ActivityLevel;
import com.matra.profile.DietaryPreference;
import com.matra.profile.Gender;
import com.matra.profile.UpsertProfileRequest;
import com.matra.profile.UserProfile;
import com.matra.profile.UserProfileRepository;
import com.matra.weight.LogWeightRequest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class DashboardAndWeightIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private UserProfileRepository userProfileRepository;

    @Autowired
    private StringRedisTemplate stringRedisTemplate;

    private record AuthInfo(UUID userId, String token) {
    }

    private AuthInfo registerUser(String email) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new RegisterRequest(email, "strongPassword123"))))
                .andExpect(status().isCreated())
                .andReturn();

        JsonNode json = objectMapper.readTree(result.getResponse().getContentAsString());
        return new AuthInfo(
                UUID.fromString(json.get("user").get("id").asText()),
                json.get("token").asText()
        );
    }

    private void setupStandardProfile(AuthInfo auth) throws Exception {
        // Male, 75 kg, 175 cm, 28 yo, MODERATE, target 70 kg in 12 weeks
        // Targets: 2190 kcal, 135.0g protein, 275.7g carbs, 60.8g fats
        UpsertProfileRequest request = new UpsertProfileRequest(
                new BigDecimal("75.00"),
                new BigDecimal("175.00"),
                28,
                Gender.MALE,
                ActivityLevel.MODERATE,
                new BigDecimal("70.00"),
                12,
                DietaryPreference.VEG
        );

        mockMvc.perform(put("/api/v1/profile")
                        .header("Authorization", "Bearer " + auth.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk());
    }

    @Test
    void dashboardSummaryBeforeProfileReturnsIncompleteWithoutCaching() throws Exception {
        AuthInfo auth = registerUser("dash-incomplete@matra.app");
        String cacheKey = "matra:daily-macros:" + auth.userId() + ":" + LocalDate.now();
        stringRedisTemplate.delete(cacheKey);

        mockMvc.perform(get("/api/v1/dashboard/summary")
                        .header("Authorization", "Bearer " + auth.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.date").value(LocalDate.now().toString()))
                .andExpect(jsonPath("$.profileCompleted").value(false))
                .andExpect(jsonPath("$.target.calories").value(0))
                .andExpect(jsonPath("$.consumed.calories").value(0))
                .andExpect(jsonPath("$.remaining.calories").value(0))
                .andExpect(jsonPath("$.overflow.calories").value(0))
                .andExpect(jsonPath("$.isOverCalories").value(false));

        assertThat(stringRedisTemplate.hasKey(cacheKey)).isFalse();
    }

    @Test
    void dashboardSummaryComputesMacrosCachesInRedisAndEvictsOnWeightLog() throws Exception {
        AuthInfo auth = registerUser("dash-summary@matra.app");
        setupStandardProfile(auth);

        String today = LocalDate.now().toString();
        String cacheKey = "matra:daily-macros:" + auth.userId() + ":" + today;
        stringRedisTemplate.delete(cacheKey);

        // Insert a meal log that stays under calories/carbs/fats but overflows protein slightly (140g > 135.0g)
        jdbcTemplate.update(
                """
                INSERT INTO meal_logs (
                    user_id, idempotency_key, meal_slot, title,
                    total_calories, total_protein_g, total_carbs_g, total_fats_g, cooking_steps_json
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, '[]'::jsonb)
                """,
                auth.userId(),
                "meal-1",
                "LUNCH",
                "Paneer Bowl",
                1200,
                new BigDecimal("140.00"),
                new BigDecimal("100.00"),
                new BigDecimal("30.00")
        );

        mockMvc.perform(get("/api/v1/dashboard/summary")
                        .header("Authorization", "Bearer " + auth.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.date").value(today))
                .andExpect(jsonPath("$.profileCompleted").value(true))
                .andExpect(jsonPath("$.target.calories").value(2190))
                .andExpect(jsonPath("$.target.proteinG").value(135.0))
                .andExpect(jsonPath("$.target.carbsG").value(275.7))
                .andExpect(jsonPath("$.target.fatsG").value(60.8))
                .andExpect(jsonPath("$.consumed.calories").value(1200))
                .andExpect(jsonPath("$.consumed.proteinG").value(140.0))
                .andExpect(jsonPath("$.consumed.carbsG").value(100.0))
                .andExpect(jsonPath("$.consumed.fatsG").value(30.0))
                .andExpect(jsonPath("$.remaining.calories").value(990))
                .andExpect(jsonPath("$.remaining.proteinG").value(0))
                .andExpect(jsonPath("$.remaining.carbsG").value(175.7))
                .andExpect(jsonPath("$.remaining.fatsG").value(30.8))
                .andExpect(jsonPath("$.overflow.calories").value(0))
                .andExpect(jsonPath("$.overflow.proteinG").value(5.0))
                .andExpect(jsonPath("$.overflow.carbsG").value(0))
                .andExpect(jsonPath("$.overflow.fatsG").value(0))
                .andExpect(jsonPath("$.isOverCalories").value(false));

        assertThat(stringRedisTemplate.hasKey(cacheKey)).isTrue();

        // Logging weight should evict the cached daily-macros key
        mockMvc.perform(post("/api/v1/weights")
                        .header("Authorization", "Bearer " + auth.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new LogWeightRequest(new BigDecimal("74.20"), false))))
                .andExpect(status().isCreated());

        assertThat(stringRedisTemplate.hasKey(cacheKey)).isFalse();

        // Insert a second meal that pushes total calories over 2190
        jdbcTemplate.update(
                """
                INSERT INTO meal_logs (
                    user_id, idempotency_key, meal_slot, title,
                    total_calories, total_protein_g, total_carbs_g, total_fats_g, cooking_steps_json
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, '[]'::jsonb)
                """,
                auth.userId(),
                "meal-2",
                "DINNER",
                "Evening Feast",
                1200,
                new BigDecimal("20.00"),
                new BigDecimal("200.00"),
                new BigDecimal("40.00")
        );

        mockMvc.perform(get("/api/v1/dashboard/summary")
                        .header("Authorization", "Bearer " + auth.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.consumed.calories").value(2400))
                .andExpect(jsonPath("$.remaining.calories").value(0))
                .andExpect(jsonPath("$.overflow.calories").value(210))
                .andExpect(jsonPath("$.overflow.proteinG").value(25.0))
                .andExpect(jsonPath("$.overflow.carbsG").value(24.3))
                .andExpect(jsonPath("$.overflow.fatsG").value(9.2))
                .andExpect(jsonPath("$.isOverCalories").value(true));
    }

    @Test
    void weightHistoryReturnsChronologicalEntriesAndDelta() throws Exception {
        AuthInfo auth = registerUser("weight-history@matra.app");
        setupStandardProfile(auth);

        mockMvc.perform(post("/api/v1/weights")
                        .header("Authorization", "Bearer " + auth.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new LogWeightRequest(new BigDecimal("74.00"), false))))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/api/v1/weights")
                        .header("Authorization", "Bearer " + auth.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new LogWeightRequest(new BigDecimal("73.25"), false))))
                .andExpect(status().isCreated());

        mockMvc.perform(get("/api/v1/weights")
                        .header("Authorization", "Bearer " + auth.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.startWeightKg").value(75.0))
                .andExpect(jsonPath("$.currentWeightKg").value(73.25))
                .andExpect(jsonPath("$.targetWeightKg").value(70.0))
                .andExpect(jsonPath("$.deltaKg").value(-1.75))
                .andExpect(jsonPath("$.entries.length()").value(3))
                .andExpect(jsonPath("$.entries[0].weightKg").value(75.0))
                .andExpect(jsonPath("$.entries[1].weightKg").value(74.0))
                .andExpect(jsonPath("$.entries[2].weightKg").value(73.25));
    }

    @Test
    void logWeightUpdatesProfileAndRecalculatesOnlyWhenRequestedAndValidatesRange() throws Exception {
        AuthInfo auth = registerUser("weight-log@matra.app");
        setupStandardProfile(auth);

        // 1. Log weight with recalculateMacros = false
        mockMvc.perform(post("/api/v1/weights")
                        .header("Authorization", "Bearer " + auth.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new LogWeightRequest(new BigDecimal("74.00"), false))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.entry.weightKg").value(74.0))
                .andExpect(jsonPath("$.recalculated").value(false))
                .andExpect(jsonPath("$.updatedProfile.currentWeightKg").value(74.0))
                .andExpect(jsonPath("$.updatedProfile.dailyCalories").value(2190))
                .andExpect(jsonPath("$.updatedProfile.dailyProteinG").value(135.0));

        UserProfile afterNoRecalc = userProfileRepository.findById(auth.userId()).orElseThrow();
        assertThat(afterNoRecalc.getCurrentWeightKg()).isEqualByComparingTo("74.00");
        assertThat(afterNoRecalc.getDailyCalories()).isEqualTo(2190);

        // 2. Log weight with recalculateMacros = true
        mockMvc.perform(post("/api/v1/weights")
                        .header("Authorization", "Bearer " + auth.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new LogWeightRequest(new BigDecimal("72.00"), true))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.entry.weightKg").value(72.0))
                .andExpect(jsonPath("$.recalculated").value(true))
                .andExpect(jsonPath("$.updatedProfile.currentWeightKg").value(72.0))
                .andExpect(jsonPath("$.updatedProfile.dailyCalories").isNumber())
                .andExpect(jsonPath("$.updatedProfile.dailyProteinG").value(129.6));

        UserProfile afterRecalc = userProfileRepository.findById(auth.userId()).orElseThrow();
        assertThat(afterRecalc.getCurrentWeightKg()).isEqualByComparingTo("72.00");
        assertThat(afterRecalc.getDailyCalories()).isNotEqualTo(2190);
        assertThat(afterRecalc.getDailyProteinG()).isEqualByComparingTo("129.6");

        // 3. Invalid weight (10.0 < 25.0) returns 400 Bad Request
        mockMvc.perform(post("/api/v1/weights")
                        .header("Authorization", "Bearer " + auth.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new LogWeightRequest(new BigDecimal("10.0"), false))))
                .andExpect(status().isBadRequest());
    }
}
