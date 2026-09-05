package com.matra.weight;

import com.matra.profile.MacroCalculatorService;
import com.matra.profile.ProfileResponse;
import com.matra.profile.UserProfile;
import com.matra.profile.UserProfileRepository;
import com.matra.profile.WeightLog;
import com.matra.profile.WeightLogRepository;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@Service
public class WeightService {

    private static final String CACHE_KEY_PREFIX = "matra:daily-macros:";

    private final WeightLogRepository weightLogRepository;
    private final UserProfileRepository userProfileRepository;
    private final MacroCalculatorService macroCalculatorService;
    private final StringRedisTemplate stringRedisTemplate;

    public WeightService(
            WeightLogRepository weightLogRepository,
            UserProfileRepository userProfileRepository,
            MacroCalculatorService macroCalculatorService,
            StringRedisTemplate stringRedisTemplate
    ) {
        this.weightLogRepository = weightLogRepository;
        this.userProfileRepository = userProfileRepository;
        this.macroCalculatorService = macroCalculatorService;
        this.stringRedisTemplate = stringRedisTemplate;
    }

    public WeightHistoryResponse getHistory(UUID userId) {
        List<WeightEntryDto> entries = weightLogRepository.findByUserIdOrderByLoggedAtAsc(userId)
                .stream()
                .map(WeightEntryDto::from)
                .toList();

        UserProfile profile = userProfileRepository.findById(userId).orElse(null);
        BigDecimal profileCurrent = profile != null ? profile.getCurrentWeightKg() : null;
        BigDecimal targetWeightKg = profile != null ? profile.getTargetWeightKg() : null;

        BigDecimal startWeightKg = !entries.isEmpty() ? entries.getFirst().weightKg() : profileCurrent;
        BigDecimal currentWeightKg = !entries.isEmpty() ? entries.getLast().weightKg() : profileCurrent;
        BigDecimal deltaKg = (startWeightKg != null && currentWeightKg != null)
                ? currentWeightKg.subtract(startWeightKg)
                : null;

        return new WeightHistoryResponse(startWeightKg, currentWeightKg, targetWeightKg, deltaKg, entries);
    }

    @Transactional
    public LogWeightResponse logWeight(UUID userId, LogWeightRequest request) {
        WeightLog savedLog = weightLogRepository.saveAndFlush(new WeightLog(userId, request.weightKg()));

        UserProfile profile = userProfileRepository.findById(userId).orElse(null);
        boolean recalculated = false;
        ProfileResponse updatedProfile = null;

        if (profile != null) {
            profile.setCurrentWeightKg(request.weightKg());
            String rateWarning = macroCalculatorService.computeRateWarning(
                    request.weightKg().doubleValue(),
                    profile.getTargetWeightKg().doubleValue(),
                    profile.getTargetWeeks()
            );

            if (request.recalculateMacros()) {
                MacroCalculatorService.MacroCalculationResult result = macroCalculatorService.calculate(
                        request.weightKg().doubleValue(),
                        profile.getHeightCm().doubleValue(),
                        profile.getAge(),
                        profile.getGender(),
                        profile.getActivityLevel(),
                        profile.getTargetWeightKg().doubleValue(),
                        profile.getTargetWeeks()
                );
                profile.setDailyCalories(result.dailyCalories());
                profile.setDailyProteinG(result.dailyProteinG());
                profile.setDailyCarbsG(result.dailyCarbsG());
                profile.setDailyFatsG(result.dailyFatsG());
                rateWarning = result.rateWarning();
                recalculated = true;
            }

            UserProfile savedProfile = userProfileRepository.saveAndFlush(profile);
            updatedProfile = ProfileResponse.from(savedProfile, rateWarning);
        }

        stringRedisTemplate.delete(CACHE_KEY_PREFIX + userId + ":" + LocalDate.now());

        return new LogWeightResponse(WeightEntryDto.from(savedLog), recalculated, updatedProfile);
    }
}
