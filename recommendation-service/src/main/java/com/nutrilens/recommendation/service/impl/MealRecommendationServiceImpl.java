package com.nutrilens.recommendation.service.impl;

import com.nutrilens.common.dto.response.FoodItemDTO;
import com.nutrilens.common.dto.response.UserSummaryDTO;
import com.nutrilens.common.exception.UnauthorizedException;
import com.nutrilens.recommendation.client.AiServiceClient;
import com.nutrilens.recommendation.client.AuthServiceClient;
import com.nutrilens.recommendation.client.MealServiceClient;
import com.nutrilens.recommendation.client.NutritionServiceClient;
import com.nutrilens.recommendation.dto.MealRecommendationResponseDTO;
import com.nutrilens.recommendation.dto.RagRecommendationRequestDTO;
import com.nutrilens.recommendation.dto.RagRecommendationResponseDTO;
import com.nutrilens.recommendation.service.MealRecommendationService;
import com.nutrilens.recommendation.store.RecommendationReadModelStore;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class MealRecommendationServiceImpl implements MealRecommendationService {

    private final AuthServiceClient authServiceClient;
    private final MealServiceClient mealServiceClient;
    private final NutritionServiceClient nutritionServiceClient;

    @Autowired(required = false)
    private RecommendationReadModelStore readModelStore;

    @Autowired(required = false)
    private AiServiceClient aiServiceClient;

    private static final Map<String, Set<String>> ALLERGY_EXCLUDED_CODES = Map.of(
            "SEAFOOD", Set.of(
                    "SHRIMP_BOILED", "GOI_CUON", "BUN_BO_HUE", "BUN_DAU_MAM_TOM",
                    "SALMON_STEAK", "SALMON_FILLET", "CANH_CHUA_CA_HOI", "CANH_CHUA",
                    "BANH_CANH", "BANH_KHOT", "BANH_TRANG_TRON", "BANH_XEO",
                    "BUN_MAM", "BUN_RIEU", "CHA_GIO", "HU_TIEU", "LAU",
                    "BANH_BEO", "BUN_CHA_CA", "MI_QUANG"
            ),
            "PEANUT", Set.of("BUN_THIT_NUONG", "GOI_CUON", "BANH_TRANG_TRON", "BO_LA_LOT", "MI_QUANG"),
            "EGG", Set.of(
                    "BOILED_EGG", "SALAD_EGG", "COM_TAM", "COM_RANG", "BANH_MI",
                    "BANH_TRANG_TRON", "CHA_GIO", "HU_TIEU", "MI_XAO", "THIT_KHO", "MI_QUANG"
            ),
            "DAIRY", Set.of("SUA_CHUA", "BANH_MI"),
            "SOY", Set.of("TOFU_STEAMED", "BUN_DAU_MAM_TOM", "BUN_RIEU")
    );

    private static final Map<String, List<String>> ALLERGY_EXCLUDED_KEYWORDS = Map.of(
            "SEAFOOD", List.of("tôm", "cua", "cá", "hải sản", "mực", "mắm tôm"),
            "PEANUT", List.of("đậu phộng", "lạc"),
            "EGG", List.of("trứng"),
            "DAIRY", List.of("sữa", "yogurt", "phô mai"),
            "SOY", List.of("đậu phụ", "đậu hũ", "đậu nành", "tàu hũ")
    );

    @Override
    public MealRecommendationResponseDTO getNextMealRecommendation(String username) {
        if (username == null || username.isBlank()) {
            throw new UnauthorizedException("Unauthorized: Authenticated username is required");
        }
        String cleanUser = username.trim();
        ZoneId vnZone = ZoneId.of("Asia/Ho_Chi_Minh");
        LocalDate today = LocalDate.now(vnZone);
        log.info("[RECOMMENDATION SERVICE] Generating next meal recommendation for: {}", cleanUser);

        // 1. Fetch user profile (CQRS Redis Read Model first -> RestClient fallback)
        UserSummaryDTO user = (readModelStore != null)
                ? readModelStore.getUserSummary(cleanUser).orElse(null)
                : null;
        if (user == null) {
            user = authServiceClient.getUserSummary(cleanUser);
            if (user != null && readModelStore != null) {
                readModelStore.saveUserSummary(user);
            }
        }
        BigDecimal targetKcal = (user != null && user.getDailyCalorieGoal() != null)
                ? BigDecimal.valueOf(user.getDailyCalorieGoal())
                : BigDecimal.valueOf(2000.0);
        String goal = (user != null && user.getFitnessGoal() != null)
                ? user.getFitnessGoal()
                : "MAINTAIN";
        List<String> healthConditions = parseCodeList(user != null ? user.getHealthConditions() : null);
        List<String> allergies = parseCodeList(user != null ? user.getAllergies() : null);

        // 2. Fetch consumed calories today (CQRS Redis Read Model first -> RestClient fallback)
        BigDecimal consumedKcal = (readModelStore != null)
                ? readModelStore.getTodayCalories(cleanUser, today).orElse(null)
                : null;
        if (consumedKcal == null) {
            consumedKcal = mealServiceClient.getTodayCalories(cleanUser);
            if (consumedKcal == null) consumedKcal = BigDecimal.ZERO;
            if (readModelStore != null) {
                readModelStore.saveTodayCalories(cleanUser, today.toString(), consumedKcal);
            }
        }

        BigDecimal remainingKcal = targetKcal.subtract(consumedKcal);

        // 3. Determine meal time slot (Asia/Ho_Chi_Minh)
        LocalTime now = LocalTime.now(vnZone);
        String mealType;
        String searchCategory;
        if (now.isBefore(LocalTime.of(10, 30)) && now.isAfter(LocalTime.of(4, 59))) {
            mealType = "Bữa Sáng (Breakfast)";
            searchCategory = "Breakfast";
        } else if (now.isBefore(LocalTime.of(15, 0))) {
            mealType = "Bữa Trưa (Lunch)";
            searchCategory = "Lunch";
        } else if (now.isBefore(LocalTime.of(17, 30))) {
            mealType = "Bữa Xế (Afternoon Snack)";
            searchCategory = "Snack";
        } else if (now.isBefore(LocalTime.of(22, 0))) {
            mealType = "Bữa Tối (Dinner)";
            searchCategory = "Dinner";
        } else {
            mealType = "Bữa Nhẹ Đêm (Late Night)";
            searchCategory = "Snack";
        }

        // 3.5 Fast L1 Redis cache hit for identical (date, slot, goal, calories, allergies)
        String cacheSignature = String.format(
                "%s:%s:%s:%s:%s",
                today,
                searchCategory,
                goal,
                consumedKcal.setScale(0, RoundingMode.HALF_UP).toPlainString(),
                String.join("-", allergies)
        );
        if (readModelStore != null) {
            Optional<MealRecommendationResponseDTO> cached =
                    readModelStore.getCachedNextMealRecommendation(cleanUser, cacheSignature);
            if (cached.isPresent()) {
                MealRecommendationResponseDTO hit = cached.get();
                log.info("[RECOMMENDATION][CACHE-HIT] user='{}' | source={} | dish='{}' ({}) | slot={} (served from Redis, skipped live RAG)",
                        cleanUser, hit.getModelSource(), hit.getRecommendedDish(), hit.getFoodCode(), searchCategory);
                return hit;
            }
        }

        // 4. Fetch dishes (CQRS Redis Read Model first -> RestClient fallback)
        List<FoodItemDTO> dishes = (readModelStore != null)
                ? readModelStore.getFoodCatalog().orElse(null)
                : null;
        if (dishes == null || dishes.isEmpty()) {
            dishes = nutritionServiceClient.getFoods(null);
            if (dishes == null || dishes.isEmpty()) {
                dishes = nutritionServiceClient.getFoods(searchCategory);
            }
            if (dishes != null && !dishes.isEmpty() && readModelStore != null) {
                readModelStore.saveFoodCatalog(dishes);
            }
        }

        // 4.5 Hard Allergy Filter: exclude allergens BEFORE ranking & BEFORE calling AI RAG
        List<FoodItemDTO> safeDishes = filterOutAllergens(dishes, allergies);

        // 4.6 Anti-repeat: deprioritize dishes recently logged by the user when alternatives exist
        List<String> recentCodesList = (readModelStore != null)
                ? readModelStore.getRecentFoodCodes(cleanUser)
                : Collections.emptyList();
        List<FoodItemDTO> candidatePool = safeDishes;
        if (safeDishes != null && safeDishes.size() > 1 && !recentCodesList.isEmpty()) {
            Set<String> recentCodes = new HashSet<>(recentCodesList);
            List<FoodItemDTO> freshDishes = safeDishes.stream()
                    .filter(d -> d.getFoodCode() == null || !recentCodes.contains(d.getFoodCode().trim().toUpperCase()))
                    .collect(Collectors.toList());
            if (!freshDishes.isEmpty()) {
                candidatePool = freshDishes;
            }
        }

        // 5. Status & local deterministic selection (serves as baseline + instant fallback if AI is offline)
        String status;
        if (remainingKcal.compareTo(BigDecimal.valueOf(200)) < 0) {
            status = "SURPLUS";
        } else if (remainingKcal.compareTo(BigDecimal.valueOf(800)) > 0) {
            status = "DEFICIT";
        } else {
            status = "ON_TRACK";
        }

        FoodItemDTO chosenDish = selectBaselineDish(candidatePool, goal, status);
        String dishName = (chosenDish != null) ? chosenDish.getDisplayName() : "";
        String foodCode = (chosenDish != null) ? chosenDish.getFoodCode() : "";
        String advice = buildBaselineAdvice(chosenDish, remainingKcal, mealType, status);
        String modelSource = "JAVA_RULE_FALLBACK";

        // 6. Delegate to AI Service RAG Recommender (Flow A -> Flow B) with automatic Resilience4j fallback
        if (aiServiceClient != null && candidatePool != null && !candidatePool.isEmpty()) {
            RagRecommendationRequestDTO ragReq = buildRagRequest(
                    cleanUser, user, goal, targetKcal, consumedKcal, remainingKcal,
                    searchCategory, recentCodesList, healthConditions, allergies, candidatePool
            );
            log.info("[RECOMMENDATION][RAG-CALL] Calling ai-service RAG recommender | user='{}' | slot={} | candidates={} | allergies={} | health={}",
                    cleanUser, searchCategory, candidatePool.size(), allergies, healthConditions);
            long ragStartMs = System.currentTimeMillis();
            Optional<RagRecommendationResponseDTO> ragOpt = aiServiceClient.suggestNextMeal(ragReq);
            long elapsedMs = System.currentTimeMillis() - ragStartMs;

            if (ragOpt.isPresent()) {
                RagRecommendationResponseDTO ragResp = ragOpt.get();
                if (ragResp.getAiReasoningSummary() != null && !ragResp.getAiReasoningSummary().isBlank()) {
                    advice = ragResp.getAiReasoningSummary().trim();
                }
                if (ragResp.getModelSource() != null && !ragResp.getModelSource().isBlank()) {
                    modelSource = ragResp.getModelSource();
                } else {
                    modelSource = "AI_RAG_GEMINI";
                }
                if (ragResp.getRecommendedDishes() != null && !ragResp.getRecommendedDishes().isEmpty()) {
                    RagRecommendationResponseDTO.RecommendedDishDTO topAiDish = ragResp.getRecommendedDishes().get(0);
                    if (topAiDish.getFoodCode() != null && !topAiDish.getFoodCode().isBlank()) {
                        foodCode = topAiDish.getFoodCode();
                    }
                    if (topAiDish.getDisplayName() != null && !topAiDish.getDisplayName().isBlank()) {
                        dishName = topAiDish.getDisplayName();
                    }
                }
                log.info("[RECOMMENDATION][RAG-USED] user='{}' | source={} | dish='{}' ({}) | elapsed={}ms",
                        cleanUser, modelSource, dishName, foodCode, elapsedMs);
            } else {
                log.warn("[RECOMMENDATION][FALLBACK] AI RAG unavailable -> using {} | user='{}' | dish='{}' ({}) | elapsed={}ms",
                        modelSource, cleanUser, dishName, foodCode, elapsedMs);
            }
        } else {
            log.info("[RECOMMENDATION][LOCAL-RULE] Skipped AI RAG (clientConfigured={}, candidates={}) -> using {} | user='{}' | dish='{}'",
                    aiServiceClient != null,
                    candidatePool != null ? candidatePool.size() : 0,
                    modelSource,
                    cleanUser,
                    dishName);
        }

        List<FoodItemDTO> candidates = (candidatePool != null)
                ? candidatePool.stream().limit(5).collect(Collectors.toList())
                : List.of();

        MealRecommendationResponseDTO response = MealRecommendationResponseDTO.builder()
                .username(cleanUser)
                .currentMealType(mealType)
                .recommendedDish(dishName)
                .foodCode(foodCode)
                .targetDailyKcal(targetKcal)
                .consumedTodayKcal(consumedKcal)
                .remainingTodayKcal(remainingKcal)
                .status(status)
                .healthGoal(goal)
                .aiAdvice(advice)
                .modelSource(modelSource)
                .candidateDishes(candidates)
                .build();

        if (readModelStore != null && !dishName.isBlank()) {
            readModelStore.saveCachedNextMealRecommendation(cleanUser, cacheSignature, response);
        }

        return response;
    }

    private FoodItemDTO selectBaselineDish(List<FoodItemDTO> candidatePool, String goal, String status) {
        if (candidatePool == null || candidatePool.isEmpty()) {
            return null;
        }
        if ("LOSE_WEIGHT".equalsIgnoreCase(goal) || "SURPLUS".equals(status)) {
            return candidatePool.stream()
                    .min((a, b) -> Double.compare(
                            a.getKcalPer100g() != null ? a.getKcalPer100g() : 0.0,
                            b.getKcalPer100g() != null ? b.getKcalPer100g() : 0.0))
                    .orElse(candidatePool.get(0));
        }
        if ("GAIN_WEIGHT".equalsIgnoreCase(goal) || "GAIN_MUSCLE".equalsIgnoreCase(goal)) {
            return candidatePool.stream()
                    .max((a, b) -> Double.compare(
                            a.getProteinPer100g() != null ? a.getProteinPer100g() : 0.0,
                            b.getProteinPer100g() != null ? b.getProteinPer100g() : 0.0))
                    .orElse(candidatePool.get(0));
        }
        return candidatePool.get(0);
    }

    private String buildBaselineAdvice(FoodItemDTO chosenDish, BigDecimal remainingKcal, String mealType, String status) {
        if (chosenDish == null) {
            return "Hiện chưa có món ăn phù hợp trong cơ sở dữ liệu để đưa ra gợi ý.";
        }
        String dishName = chosenDish.getDisplayName();
        StringBuilder advice = new StringBuilder();
        advice.append("Bạn còn lại khoảng ").append(remainingKcal.max(BigDecimal.ZERO).setScale(0, RoundingMode.HALF_UP))
                .append(" kcal cho ngày hôm nay. ");
        if ("SURPLUS".equals(status)) {
            advice.append("Lượng calo đã gần chạm ngưỡng mục tiêu TDEE. Cho ").append(mealType)
                    .append(", hãy ưu tiên các món thanh đạm, giàu rau xanh như ")
                    .append(dishName).append(" để giữ mức cân bằng lý tưởng.");
        } else if ("DEFICIT".equals(status)) {
            advice.append("Bạn còn thâm hụt calo khá nhiều. Hãy nạp đủ năng lượng với món ")
                    .append(dishName).append(" giàu dinh dưỡng, kết hợp protein để tối ưu hóa quá trình trao đổi chất.");
        } else {
            advice.append("Bạn đang duy trì tiến độ calo rất tốt! Món ")
                    .append(dishName).append(" là lựa chọn hài hòa về đạm, tinh bột và vi chất cho ")
                    .append(mealType).append(".");
        }
        return advice.toString();
    }

    private RagRecommendationRequestDTO buildRagRequest(
            String cleanUser,
            UserSummaryDTO user,
            String goal,
            BigDecimal targetKcal,
            BigDecimal consumedKcal,
            BigDecimal remainingKcal,
            String searchCategory,
            List<String> recentCodes,
            List<String> healthConditions,
            List<String> allergies,
            List<FoodItemDTO> candidatePool) {

        double safeRemaining = Math.max(0.0, remainingKcal.doubleValue());
        double targetMealKcal = Math.max(200.0, Math.min(safeRemaining > 0 ? safeRemaining : 400.0, targetKcal.doubleValue() * 0.35));

        RagRecommendationRequestDTO.UserContextDTO userCtx = RagRecommendationRequestDTO.UserContextDTO.builder()
                .userId(user != null ? user.getId() : null)
                .username(cleanUser)
                .fitnessGoal(goal)
                .weightKg(user != null && user.getWeightKg() != null ? user.getWeightKg() : 65.0)
                .heightCm(user != null && user.getHeightCm() != null ? user.getHeightCm() : 170.0)
                .dailyCalorieGoal(targetKcal.intValue())
                .todayConsumedKcal(consumedKcal.doubleValue())
                .remainingKcalToday(safeRemaining)
                .targetMealType(searchCategory.toUpperCase(Locale.ROOT))
                .targetMealKcal(targetMealKcal)
                .targetMealProteinG("GAIN_WEIGHT".equalsIgnoreCase(goal) ? 30.0 : 22.0)
                .alreadyEatenFoods(recentCodes != null ? recentCodes : Collections.emptyList())
                .healthConditions(healthConditions)
                .allergies(allergies)
                .build();

        List<RagRecommendationRequestDTO.CandidateFoodDTO> candidates = candidatePool.stream()
                .map(f -> RagRecommendationRequestDTO.CandidateFoodDTO.builder()
                        .foodCode(f.getFoodCode())
                        .displayName(f.getDisplayName())
                        .category(f.getCategory() != null ? f.getCategory() : "Dinner")
                        .foodType(f.getFoodType() != null && !f.getFoodType().isBlank() ? f.getFoodType() : "COMPOSITE_DISH")
                        .densityGramsPerCm3(f.getDensityGPerCm3() != null ? f.getDensityGPerCm3() : 1.0)
                        .servingWeightG(f.getServingWeightG() != null ? f.getServingWeightG() : 150.0)
                        .kcalPer100g(f.getKcalPer100g() != null ? f.getKcalPer100g() : 100.0)
                        .proteinPer100g(f.getProteinPer100g() != null ? f.getProteinPer100g() : 5.0)
                        .carbPer100g(f.getCarbPer100g() != null ? f.getCarbPer100g() : 10.0)
                        .fatPer100g(f.getFatPer100g() != null ? f.getFatPer100g() : 2.0)
                        .emoji(f.getEmoji() != null ? f.getEmoji() : "🍲")
                        .iconType(f.getIconType() != null ? f.getIconType() : "salad")
                        .iconBgColor(f.getIconBgColor() != null ? f.getIconBgColor() : "#FFEFE6")
                        .iconColor(f.getIconColor() != null ? f.getIconColor() : "#F37340")
                        .build())
                .collect(Collectors.toList());

        return RagRecommendationRequestDTO.builder()
                .userContext(userCtx)
                .candidateFoods(candidates)
                .build();
    }

    private List<FoodItemDTO> filterOutAllergens(List<FoodItemDTO> dishes, List<String> allergies) {
        if (dishes == null || dishes.isEmpty() || allergies == null || allergies.isEmpty()) {
            return dishes;
        }
        return dishes.stream()
                .filter(d -> !isAllergenicDish(d, allergies))
                .collect(Collectors.toList());
    }

    private boolean isAllergenicDish(FoodItemDTO dish, List<String> allergies) {
        if (dish == null) return false;
        Set<String> expandedAllergies = expandAllergyTaxonomy(allergies);
        // 1. Primary defense: DB-driven allergen_tags (automatically covers all 58 classes + Admin Flywheel foods)
        List<String> dbAllergenTags = parseCodeList(dish.getAllergenTags());
        if (!dbAllergenTags.isEmpty()) {
            for (String tag : dbAllergenTags) {
                if (expandedAllergies.contains(tag)) {
                    return true;
                }
            }
        }
        // 2. Defense-in-depth fallback: canonical code & Vietnamese keyword matching
        String code = dish.getFoodCode() != null ? dish.getFoodCode().trim().toUpperCase(Locale.ROOT) : "";
        String name = dish.getDisplayName() != null ? dish.getDisplayName().trim().toLowerCase(Locale.ROOT) : "";
        for (String allergy : expandedAllergies) {
            Set<String> blockedCodes = ALLERGY_EXCLUDED_CODES.get(allergy);
            if (blockedCodes != null && blockedCodes.contains(code)) {
                return true;
            }
            List<String> blockedKeywords = ALLERGY_EXCLUDED_KEYWORDS.get(allergy);
            if (blockedKeywords != null) {
                for (String kw : blockedKeywords) {
                    if (name.contains(kw)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private Set<String> expandAllergyTaxonomy(List<String> allergies) {
        Set<String> expanded = new java.util.LinkedHashSet<>();
        if (allergies == null) return expanded;
        for (String raw : allergies) {
            if (raw == null || raw.isBlank()) continue;
            String base = raw.split(":", 2)[0].trim().toUpperCase(Locale.ROOT);
            if (base.isEmpty() || "NONE".equals(base)) continue;
            expanded.add(base);
            if ("SEAFOOD".equals(base)) {
                expanded.add("CRUSTACEAN");
                expanded.add("FISH");
                expanded.add("MOLLUSK");
            } else if ("CRUSTACEAN".equals(base) || "FISH".equals(base) || "MOLLUSK".equals(base)) {
                expanded.add("SEAFOOD");
            }
        }
        return expanded;
    }

    private List<String> parseCodeList(String csv) {
        if (csv == null || csv.isBlank()) {
            return Collections.emptyList();
        }
        return Arrays.stream(csv.split(","))
                .map(String::trim)
                .filter(s -> !s.isBlank())
                .map(s -> s.split(":", 2)[0].trim().toUpperCase(Locale.ROOT))
                .filter(s -> !s.isBlank() && !"NONE".equals(s))
                .distinct()
                .collect(Collectors.toList());
    }
}
