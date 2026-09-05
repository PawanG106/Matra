package com.matra.profile;

import com.matra.auth.AuthenticatedUser;
import jakarta.validation.Valid;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

@RestController
@RequestMapping("/api/v1/profile")
public class ProfileController {

    private final UserProfileRepository userProfileRepository;
    private final WeightLogRepository weightLogRepository;
    private final MacroCalculatorService macroCalculatorService;
    private final StringRedisTemplate stringRedisTemplate;

    public ProfileController(
            UserProfileRepository userProfileRepository,
            WeightLogRepository weightLogRepository,
            MacroCalculatorService macroCalculatorService,
            StringRedisTemplate stringRedisTemplate
    ) {
        this.userProfileRepository = userProfileRepository;
        this.weightLogRepository = weightLogRepository;
        this.macroCalculatorService = macroCalculatorService;
        this.stringRedisTemplate = stringRedisTemplate;
    }

    @GetMapping
    public ResponseEntity<ProfileResponse> getProfile(@AuthenticationPrincipal AuthenticatedUser user) {
        return userProfileRepository.findById(user.id())
                .map(profile -> {
                    String rateWarning = macroCalculatorService.computeRateWarning(
                            profile.getCurrentWeightKg().doubleValue(),
                            profile.getTargetWeightKg().doubleValue(),
                            profile.getTargetWeeks()
                    );
                    return ResponseEntity.ok(ProfileResponse.from(profile, rateWarning));
                })
                .orElseGet(() -> ResponseEntity.ok(ProfileResponse.incomplete()));
    }

    @PutMapping
    @Transactional
    public ResponseEntity<ProfileResponse> upsertProfile(
            @AuthenticationPrincipal AuthenticatedUser user,
            @Valid @RequestBody UpsertProfileRequest request
    ) {
        MacroCalculatorService.MacroCalculationResult result = macroCalculatorService.calculate(
                request.currentWeightKg().doubleValue(),
                request.heightCm().doubleValue(),
                request.age(),
                request.gender(),
                request.activityLevel(),
                request.targetWeightKg().doubleValue(),
                request.targetWeeks()
        );

        var existingProfileOpt = userProfileRepository.findById(user.id());
        boolean isFirstSetup = existingProfileOpt.isEmpty();

        UserProfile profile = existingProfileOpt.orElseGet(() -> new UserProfile(user.id()));
        profile.setCurrentWeightKg(request.currentWeightKg());
        profile.setHeightCm(request.heightCm());
        profile.setAge(request.age());
        profile.setGender(request.gender());
        profile.setActivityLevel(request.activityLevel());
        profile.setTargetWeightKg(request.targetWeightKg());
        profile.setTargetWeeks(request.targetWeeks());
        profile.setDietaryPreference(request.dietaryPreference());
        profile.setDailyCalories(result.dailyCalories());
        profile.setDailyProteinG(result.dailyProteinG());
        profile.setDailyCarbsG(result.dailyCarbsG());
        profile.setDailyFatsG(result.dailyFatsG());

        UserProfile savedProfile = userProfileRepository.saveAndFlush(profile);

        if (isFirstSetup) {
            weightLogRepository.save(new WeightLog(user.id(), request.currentWeightKg()));
        }

        stringRedisTemplate.delete("matra:daily-macros:" + user.id() + ":" + LocalDate.now());

        return ResponseEntity.ok(ProfileResponse.from(savedProfile, result.rateWarning()));
    }
}
