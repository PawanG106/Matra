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
import com.matra.profile.WeightLog;
import com.matra.profile.WeightLogRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class ProfileIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private UserProfileRepository userProfileRepository;

    @Autowired
    private WeightLogRepository weightLogRepository;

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

    @Test
    void getProfileBeforeSetupReturnsProfileCompletedFalse() throws Exception {
        AuthInfo auth = registerUser("new-profile@matra.app");

        mockMvc.perform(get("/api/v1/profile")
                        .header("Authorization", "Bearer " + auth.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.profileCompleted").value(false))
                .andExpect(jsonPath("$.dailyCalories").isEmpty())
                .andExpect(jsonPath("$.dietaryPreference").isEmpty());
    }

    @Test
    void initialProfileSetupCalculatesMifflinStJeorMacrosAndCreatesWeightLog() throws Exception {
        AuthInfo auth = registerUser("setup-profile@matra.app");

        // Pre-seed Redis key to verify cache eviction on PUT /api/v1/profile
        String cacheKey = "matra:daily-macros:" + auth.userId() + ":" + LocalDate.now();
        stringRedisTemplate.opsForValue().set(cacheKey, "cached", Duration.ofMinutes(5));

        // Male, 75 kg, 175 cm, 28 yo, MODERATE (1.55), target 70 kg in 12 weeks (~0.42 kg/wk loss)
        // BMR = 10*75 + 6.25*175 - 5*28 + 5 = 1708.75
        // TDEE = 1708.75 * 1.55 = 2648.5625
        // Adj = (70 - 75) * 7700 / (12 * 7) = -458.3333...
        // Target kcal = round(2190.229) = 2190
        // Protein = 1.8 * 75 = 135.0g
        // Fats = (0.25 * 2190) / 9 = 60.8g
        // Carbs = (2190 - 135*4 - 60.8*9) / 4 = 275.7g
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
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.profileCompleted").value(true))
                .andExpect(jsonPath("$.dietaryPreference").value("VEG"))
                .andExpect(jsonPath("$.dailyCalories").value(2190))
                .andExpect(jsonPath("$.dailyProteinG").value(135.0))
                .andExpect(jsonPath("$.dailyFatsG").value(60.8))
                .andExpect(jsonPath("$.dailyCarbsG").value(275.7))
                .andExpect(jsonPath("$.rateWarning").isEmpty())
                .andExpect(jsonPath("$.updatedAt").isNotEmpty());

        UserProfile saved = userProfileRepository.findById(auth.userId()).orElseThrow();
        assertThat(saved.getDietaryPreference()).isEqualTo(DietaryPreference.VEG);
        assertThat(saved.getDailyCalories()).isEqualTo(2190);

        List<WeightLog> logs = weightLogRepository.findByUserIdOrderByLoggedAtDesc(auth.userId());
        assertThat(logs).hasSize(1);
        assertThat(logs.get(0).getWeightKg()).isEqualByComparingTo("75.00");

        assertThat(stringRedisTemplate.hasKey(cacheKey)).isFalse();
    }

    @Test
    void aggressiveTimeframeReturnsRateWarningAndStillSavesProfile() throws Exception {
        AuthInfo auth = registerUser("aggressive@matra.app");

        // 10 kg loss in 4 weeks = 2.50 kg/wk (> 1.0 kg/wk guideline)
        UpsertProfileRequest request = new UpsertProfileRequest(
                new BigDecimal("80.00"),
                new BigDecimal("170.00"),
                30,
                Gender.FEMALE,
                ActivityLevel.LIGHT,
                new BigDecimal("70.00"),
                4,
                DietaryPreference.NON_VEG
        );

        mockMvc.perform(put("/api/v1/profile")
                        .header("Authorization", "Bearer " + auth.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.profileCompleted").value(true))
                .andExpect(jsonPath("$.dailyCalories").value(1200))
                .andExpect(jsonPath("$.rateWarning").value(
                        "Projected weekly weight loss (2.50 kg/wk) exceeds the safe 1.0 kg/week guideline."
                ));

        assertThat(userProfileRepository.findById(auth.userId())).isPresent();
    }

    @Test
    void updatingProfileUpdatesExistingRowWithoutDuplicatingWeightLogs() throws Exception {
        AuthInfo auth = registerUser("update-profile@matra.app");

        UpsertProfileRequest initial = new UpsertProfileRequest(
                new BigDecimal("72.00"),
                new BigDecimal("178.00"),
                26,
                Gender.OTHER,
                ActivityLevel.ACTIVE,
                new BigDecimal("70.00"),
                8,
                DietaryPreference.NON_VEG
        );

        mockMvc.perform(put("/api/v1/profile")
                        .header("Authorization", "Bearer " + auth.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(initial)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.dietaryPreference").value("NON_VEG"));

        UpsertProfileRequest updated = new UpsertProfileRequest(
                new BigDecimal("71.00"),
                new BigDecimal("178.00"),
                26,
                Gender.OTHER,
                ActivityLevel.VERY_ACTIVE,
                new BigDecimal("70.00"),
                8,
                DietaryPreference.VEGAN
        );

        mockMvc.perform(put("/api/v1/profile")
                        .header("Authorization", "Bearer " + auth.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(updated)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.profileCompleted").value(true))
                .andExpect(jsonPath("$.dietaryPreference").value("VEGAN"))
                .andExpect(jsonPath("$.currentWeightKg").value(71.0));

        UserProfile persisted = userProfileRepository.findById(auth.userId()).orElseThrow();
        assertThat(persisted.getDietaryPreference()).isEqualTo(DietaryPreference.VEGAN);
        assertThat(persisted.getActivityLevel()).isEqualTo(ActivityLevel.VERY_ACTIVE);

        List<WeightLog> logs = weightLogRepository.findByUserIdOrderByLoggedAtDesc(auth.userId());
        assertThat(logs).hasSize(1);
    }

    @Test
    void physiologicallyInvalidInputReturnsBadRequest() throws Exception {
        AuthInfo auth = registerUser("invalid-profile@matra.app");

        UpsertProfileRequest invalid = new UpsertProfileRequest(
                new BigDecimal("10.00"),
                new BigDecimal("175.00"),
                5,
                Gender.MALE,
                ActivityLevel.MODERATE,
                new BigDecimal("70.00"),
                12,
                DietaryPreference.VEG
        );

        mockMvc.perform(put("/api/v1/profile")
                        .header("Authorization", "Bearer " + auth.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(invalid)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.fieldErrors.currentWeightKg").isNotEmpty())
                .andExpect(jsonPath("$.fieldErrors.age").isNotEmpty());
    }
}
