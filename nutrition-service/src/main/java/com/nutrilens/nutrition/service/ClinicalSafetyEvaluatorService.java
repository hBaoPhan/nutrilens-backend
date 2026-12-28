package com.nutrilens.nutrition.service;

import com.nutrilens.nutrition.dto.*;
import com.nutrilens.nutrition.entity.FoodAllergenProfile;
import com.nutrilens.nutrition.entity.FoodDensity;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;

/**
 * Single Source of Truth Clinical Safety Evaluator for AR-NutriLens.
 *
 * Combines:
 *  1. DB-driven ingredient allergen profiles (`food_allergen_profiles`: CONTAINS / HIDDEN_SAUCE / MAY_CONTAIN)
 *  2. DB `food_densities.allergen_tags` & `condition_risks` (covers newly added Admin Flywheel dishes)
 *  3. AI Vision visual allergen signals (for external CUSTOM_* dishes & real-time visual verification)
 *  4. Hierarchical Big-9 allergen taxonomy (SEAFOOD <-> CRUSTACEAN / FISH / MOLLUSK + GLUTEN / SESAME / TREE_NUT)
 *  5. Per-allergy user severity (`SEVERE` vs `MILD`) with fail-safe default `SEVERE`
 *  6. Dose-aware chronic condition thresholds (Glycemic Load, Sodium mg, Purine mg, Saturated Fat g + daily intake)
 */
@Service
public class ClinicalSafetyEvaluatorService {

    private static final Set<String> SEAFOOD_SUBTYPES = Set.of("CRUSTACEAN", "FISH", "MOLLUSK");

    private static final Map<String, String> ALLERGEN_LABELS_VN = Map.ofEntries(
            Map.entry("SEAFOOD", "Hải sản"),
            Map.entry("CRUSTACEAN", "Giáp xác (Tôm/Cua/Mắm ruốc)"),
            Map.entry("FISH", "Cá & Nước mắm"),
            Map.entry("MOLLUSK", "Nhuyễn thể (Mực/Nghêu/Ốc)"),
            Map.entry("PEANUT", "Đậu phộng / Lạc"),
            Map.entry("EGG", "Trứng"),
            Map.entry("DAIRY", "Sữa / Lactose"),
            Map.entry("SOY", "Đậu nành"),
            Map.entry("GLUTEN", "Gluten / Lúa mì"),
            Map.entry("SESAME", "Mè / Vừng"),
            Map.entry("TREE_NUT", "Hạt cây")
    );

    public record UserAllergyPreference(String code, String severity) {}

    public record EvaluatedComponentInput(
            ComponentNutritionResultDTO resultDto,
            FoodDensity catalogFood,
            List<FoodAllergenProfile> dbProfiles,
            List<String> aiAllergenTags,
            List<String> aiConditionRisks,
            Map<String, String> aiAllergenPresence,
            String visualAllergenNotes
    ) {}

    /**
     * Parses CSV such as "SEAFOOD:SEVERE,DAIRY:MILD,PEANUT" into deduplicated preferences.
     * Unspecified severity defaults to SEVERE for clinical fail-safety.
     */
    public List<UserAllergyPreference> parseUserAllergies(String allergiesCsv) {
        if (allergiesCsv == null || allergiesCsv.isBlank()) {
            return Collections.emptyList();
        }
        Map<String, UserAllergyPreference> byCode = new LinkedHashMap<>();
        for (String raw : allergiesCsv.split(",")) {
            String token = raw.trim().toUpperCase(Locale.ROOT);
            if (token.isEmpty() || "NONE".equals(token)) {
                continue;
            }
            String[] parts = token.split(":", 2);
            String code = parts[0].trim();
            if (code.isEmpty() || !code.matches("^[A-Z0-9_]+$")) {
                continue;
            }
            String severity = (parts.length > 1 && "MILD".equals(parts[1].trim())) ? "MILD" : "SEVERE";
            UserAllergyPreference existing = byCode.get(code);
            // If duplicated, keep the stricter SEVERE setting
            if (existing == null || "SEVERE".equals(severity)) {
                byCode.put(code, new UserAllergyPreference(code, severity));
            }
        }
        return new ArrayList<>(byCode.values());
    }

    public Set<String> parseCodeSet(String csv) {
        if (csv == null || csv.isBlank()) {
            return Collections.emptySet();
        }
        Set<String> out = new LinkedHashSet<>();
        for (String raw : csv.split(",")) {
            String token = raw.trim().toUpperCase(Locale.ROOT);
            if (!token.isEmpty() && !"NONE".equals(token) && token.matches("^[A-Z0-9_]+$")) {
                out.add(token);
            }
        }
        return out;
    }

    /**
     * Checks hierarchical match between a user's declared allergy and a dish allergen code.
     * - User `SEAFOOD` matches SEAFOOD, CRUSTACEAN, FISH, MOLLUSK.
     * - User `CRUSTACEAN`/`FISH`/`MOLLUSK` matches itself OR generic `SEAFOOD` tag (fail-safe when DB/AI only tagged generic SEAFOOD).
     */
    public boolean allergenMatches(String userAllergyCode, String dishAllergenCode) {
        if (userAllergyCode == null || dishAllergenCode == null) return false;
        String u = userAllergyCode.trim().toUpperCase(Locale.ROOT);
        String d = dishAllergenCode.trim().toUpperCase(Locale.ROOT);
        if (u.equals(d)) return true;
        if ("SEAFOOD".equals(u) && SEAFOOD_SUBTYPES.contains(d)) return true;
        return SEAFOOD_SUBTYPES.contains(u) && "SEAFOOD".equals(d);
    }

    /**
     * Merges DB ingredient profiles, DB generic allergen_tags, and AI Vision signals for a single component.
     */
    public List<FoodAllergenDetailDTO> resolveComponentAllergens(EvaluatedComponentInput input) {
        Map<String, FoodAllergenDetailDTO> merged = new LinkedHashMap<>();

        // 1. Granular DB ingredient profiles (highest precision)
        if (input.dbProfiles() != null) {
            for (FoodAllergenProfile profile : input.dbProfiles()) {
                if (profile == null || profile.getAllergenCode() == null) continue;
                String code = profile.getAllergenCode().trim().toUpperCase(Locale.ROOT);
                String presence = normalizePresence(profile.getPresenceType());
                String key = code + "|" + presence;
                merged.put(key, FoodAllergenDetailDTO.builder()
                        .allergenCode(code)
                        .presenceType(presence)
                        .ingredientSource(profile.getIngredientSource())
                        .removable(Boolean.TRUE.equals(profile.getIsRemovable()))
                        .build());
            }
        }

        // 2. DB food_densities.allergen_tags (defense-in-depth for newly added Admin Flywheel foods)
        if (input.catalogFood() != null && input.catalogFood().getAllergenTags() != null) {
            for (String tag : parseCodeSet(input.catalogFood().getAllergenTags())) {
                if (!hasAllergenCoverage(merged.values(), tag)) {
                    merged.put(tag + "|CONTAINS", FoodAllergenDetailDTO.builder()
                            .allergenCode(tag)
                            .presenceType("CONTAINS")
                            .ingredientSource("Thành phần danh mục " + ALLERGEN_LABELS_VN.getOrDefault(tag, tag))
                            .removable(false)
                            .build());
                }
            }
        }

        // 3. AI Vision detected allergens (essential for CUSTOM_* external dishes & visual verification)
        if (input.aiAllergenTags() != null) {
            Map<String, String> presenceMap = input.aiAllergenPresence() != null
                    ? input.aiAllergenPresence()
                    : Collections.emptyMap();
            for (String rawTag : input.aiAllergenTags()) {
                if (rawTag == null || rawTag.isBlank()) continue;
                String tag = rawTag.trim().toUpperCase(Locale.ROOT);
                if (!tag.matches("^[A-Z0-9_]+$")) continue;
                String aiPresence = normalizePresence(presenceMap.getOrDefault(tag, "CONTAINS"));
                if (!hasAllergenCoverage(merged.values(), tag)) {
                    String sourceText = (input.visualAllergenNotes() != null && !input.visualAllergenNotes().isBlank())
                            ? input.visualAllergenNotes().trim()
                            : "AI Vision phát hiện dấu hiệu " + ALLERGEN_LABELS_VN.getOrDefault(tag, tag);
                    merged.put(tag + "|" + aiPresence, FoodAllergenDetailDTO.builder()
                            .allergenCode(tag)
                            .presenceType(aiPresence)
                            .ingredientSource(sourceText)
                            .removable("MAY_CONTAIN".equals(aiPresence))
                            .build());
                }
            }
        }

        return new ArrayList<>(merged.values());
    }

    public ClinicalEvaluationDTO evaluateMeal(
            List<EvaluatedComponentInput> components,
            MultiVolumetricNutritionRequestDTO request
    ) {
        List<UserAllergyPreference> userAllergies = parseUserAllergies(request.getUserAllergies());
        Set<String> userConditions = parseCodeSet(request.getUserHealthConditions());

        BigDecimal totalGl = BigDecimal.ZERO;
        BigDecimal totalSodium = BigDecimal.ZERO;
        BigDecimal totalPurine = BigDecimal.ZERO;
        BigDecimal totalSatFat = BigDecimal.ZERO;
        BigDecimal totalMealCarb = BigDecimal.ZERO;
        BigDecimal totalMealFat = BigDecimal.ZERO;

        List<ClinicalAlertDTO> alerts = new ArrayList<>();
        Set<String> emittedAllergyKeys = new HashSet<>();
        boolean hasCriticalAllergy = false;
        boolean requiresSafetyConfirmation = false;

        Set<String> mealConditionTags = new LinkedHashSet<>();
        Map<String, String> conditionTriggerFoodNames = new LinkedHashMap<>();

        for (EvaluatedComponentInput comp : components) {
            ComponentNutritionResultDTO dto = comp.resultDto();
            List<FoodAllergenDetailDTO> resolvedAllergens = resolveComponentAllergens(comp);

            // Populate enriched clinical fields back onto each component DTO
            dto.setAllergenDetails(resolvedAllergens);
            Set<String> compAllergenCodes = new LinkedHashSet<>();
            for (FoodAllergenDetailDTO d : resolvedAllergens) {
                compAllergenCodes.add(d.getAllergenCode());
            }
            dto.setAllergenTags(new ArrayList<>(compAllergenCodes));

            Set<String> compConditions = new LinkedHashSet<>();
            if (comp.catalogFood() != null) {
                compConditions.addAll(parseCodeSet(comp.catalogFood().getConditionRisks()));
            }
            if (comp.aiConditionRisks() != null) {
                for (String c : comp.aiConditionRisks()) {
                    if (c != null && !c.isBlank()) {
                        compConditions.add(c.trim().toUpperCase(Locale.ROOT));
                    }
                }
            }
            dto.setConditionRisks(new ArrayList<>(compConditions));
            for (String c : compConditions) {
                mealConditionTags.add(c);
                conditionTriggerFoodNames.putIfAbsent(c, dto.getDisplayName());
            }

            // Compute dose-aware clinical metrics for this component
            BigDecimal weightFactor = (dto.getEstimatedWeightGrams() != null)
                    ? dto.getEstimatedWeightGrams().divide(BigDecimal.valueOf(100), 4, RoundingMode.HALF_UP)
                    : BigDecimal.ONE;
            BigDecimal compCarb = dto.getCarbGrams() != null ? dto.getCarbGrams() : BigDecimal.ZERO;
            BigDecimal compFat = dto.getFatGrams() != null ? dto.getFatGrams() : BigDecimal.ZERO;
            totalMealCarb = totalMealCarb.add(compCarb);
            totalMealFat = totalMealFat.add(compFat);

            Integer gi = comp.catalogFood() != null ? comp.catalogFood().getGlycemicIndex() : null;
            if (gi == null && compConditions.contains("DIABETES") && compCarb.compareTo(BigDecimal.ZERO) > 0) {
                gi = 70; // Conservative high-GI fallback for AI-flagged external dishes
            }
            BigDecimal compGl = (gi != null && gi > 0 && compCarb.compareTo(BigDecimal.ZERO) > 0)
                    ? compCarb.multiply(BigDecimal.valueOf(gi)).divide(BigDecimal.valueOf(100), 1, RoundingMode.HALF_UP)
                    : BigDecimal.ZERO;
            dto.setGlycemicIndex(gi);
            dto.setGlycemicLoad(compGl);
            totalGl = totalGl.add(compGl);

            BigDecimal compSodium = (comp.catalogFood() != null && comp.catalogFood().getSodiumMgPer100g() != null)
                    ? comp.catalogFood().getSodiumMgPer100g().multiply(weightFactor).setScale(0, RoundingMode.HALF_UP)
                    : (compConditions.contains("HYPERTENSION") ? BigDecimal.valueOf(450) : BigDecimal.ZERO);
            dto.setEstimatedSodiumMg(compSodium);
            totalSodium = totalSodium.add(compSodium);

            BigDecimal compPurine = (comp.catalogFood() != null && comp.catalogFood().getPurineMgPer100g() != null)
                    ? comp.catalogFood().getPurineMgPer100g().multiply(weightFactor).setScale(0, RoundingMode.HALF_UP)
                    : (compConditions.contains("GOUT") ? BigDecimal.valueOf(120) : BigDecimal.ZERO);
            dto.setEstimatedPurineMg(compPurine);
            totalPurine = totalPurine.add(compPurine);

            BigDecimal compSatFat = (comp.catalogFood() != null && comp.catalogFood().getSaturatedFatGPer100g() != null)
                    ? comp.catalogFood().getSaturatedFatGPer100g().multiply(weightFactor).setScale(1, RoundingMode.HALF_UP)
                    : (compConditions.contains("DYSLIPIDEMIA")
                        ? compFat.multiply(new BigDecimal("0.35")).setScale(1, RoundingMode.HALF_UP)
                        : BigDecimal.ZERO);
            dto.setEstimatedSaturatedFatG(compSatFat);
            totalSatFat = totalSatFat.add(compSatFat);

            // 1. Evaluate Allergen Matches for this component
            for (UserAllergyPreference pref : userAllergies) {
                for (FoodAllergenDetailDTO detail : resolvedAllergens) {
                    if (!allergenMatches(pref.code(), detail.getAllergenCode())) {
                        continue;
                    }
                    String dedupeKey = dto.getFoodCode() + "|" + detail.getAllergenCode() + "|" + detail.getPresenceType();
                    if (!emittedAllergyKeys.add(dedupeKey)) {
                        continue;
                    }

                    boolean isSevereUser = "SEVERE".equals(pref.severity());
                    boolean isConfirmedOrHidden = !"MAY_CONTAIN".equals(detail.getPresenceType());
                    String alertSeverity;
                    if (isSevereUser && isConfirmedOrHidden) {
                        alertSeverity = "CRITICAL";
                        hasCriticalAllergy = true;
                        requiresSafetyConfirmation = true;
                    } else if (isSevereUser) {
                        alertSeverity = "HIGH";
                        hasCriticalAllergy = true;
                        requiresSafetyConfirmation = true;
                    } else if (isConfirmedOrHidden) {
                        alertSeverity = "HIGH";
                    } else {
                        alertSeverity = "MODERATE";
                    }

                    String label = ALLERGEN_LABELS_VN.getOrDefault(detail.getAllergenCode(), detail.getAllergenCode());
                    String presencePrefix = switch (detail.getPresenceType()) {
                        case "HIDDEN_SAUCE" -> "Dị ứng ẩn trong gia vị/nước dùng";
                        case "MAY_CONTAIN" -> "Có thể chứa qua topping/nước chấm";
                        default -> "Thành phần chính chứa";
                    };
                    String severityNote = isSevereUser ? "Mức nặng" : "Nhạy cảm nhẹ";
                    String actionHint = detail.isRemovable()
                            ? " Bạn có thể yêu cầu bỏ thành phần này trước khi dùng."
                            : " Tránh sử dụng món này để đảm bảo an toàn.";

                    alerts.add(ClinicalAlertDTO.builder()
                            .code(detail.getAllergenCode())
                            .category("ALLERGY")
                            .severity(alertSeverity)
                            .presenceType(detail.getPresenceType())
                            .triggerFoodCode(dto.getFoodCode())
                            .triggerFoodName(dto.getDisplayName())
                            .ingredientSource(detail.getIngredientSource())
                            .removable(detail.isRemovable())
                            .title("Dị ứng " + label + " (" + severityNote + ")")
                            .message(dto.getDisplayName() + " — " + presencePrefix + ": " + detail.getIngredientSource() + "." + actionHint)
                            .metricSummary(detail.isRemovable() ? "Có thể bỏ thành phần" : "Không thể tách rời")
                            .build());
                }
            }
        }

        // 2. Evaluate Dose-Aware Chronic Condition Risks
        evaluateConditionAlerts(
                userConditions,
                mealConditionTags,
                conditionTriggerFoodNames,
                totalGl,
                totalSodium,
                totalPurine,
                totalSatFat,
                totalMealCarb,
                totalMealFat,
                request,
                alerts
        );

        // Sort alerts: CRITICAL -> HIGH -> MODERATE -> INFO
        alerts.sort(Comparator.comparingInt(a -> severityRank(a.getSeverity())));

        String overallRiskLevel = computeOverallRiskLevel(alerts, hasCriticalAllergy);

        return ClinicalEvaluationDTO.builder()
                .hasCriticalAllergy(hasCriticalAllergy)
                .requiresSafetyConfirmation(requiresSafetyConfirmation)
                .overallRiskLevel(overallRiskLevel)
                .mealGlycemicLoad(totalGl.setScale(1, RoundingMode.HALF_UP))
                .mealSodiumMg(totalSodium.setScale(0, RoundingMode.HALF_UP))
                .mealPurineMg(totalPurine.setScale(0, RoundingMode.HALF_UP))
                .mealSaturatedFatG(totalSatFat.setScale(1, RoundingMode.HALF_UP))
                .alerts(alerts)
                .build();
    }

    private void evaluateConditionAlerts(
            Set<String> userConditions,
            Set<String> mealConditionTags,
            Map<String, String> triggerFoodNames,
            BigDecimal mealGl,
            BigDecimal mealSodium,
            BigDecimal mealPurine,
            BigDecimal mealSatFat,
            BigDecimal mealCarb,
            BigDecimal mealFat,
            MultiVolumetricNutritionRequestDTO request,
            List<ClinicalAlertDTO> alerts
    ) {
        if (userConditions.isEmpty()) return;

        BigDecimal todayCarb = request.getTodayConsumedCarbG() != null ? request.getTodayConsumedCarbG() : BigDecimal.ZERO;
        BigDecimal projectedDailyCarb = todayCarb.add(mealCarb);
        BigDecimal todaySodium = request.getTodayConsumedSodiumMg() != null ? request.getTodayConsumedSodiumMg() : BigDecimal.ZERO;
        BigDecimal projectedDailySodium = todaySodium.add(mealSodium);

        // DIABETES: Dose-aware Glycemic Load (GL >= 20 HIGH, 11..19 MODERATE) + daily Carb budget
        if (userConditions.contains("DIABETES")) {
            double glVal = mealGl.doubleValue();
            double dailyCarbVal = projectedDailyCarb.doubleValue();
            if (glVal >= 20.0 || dailyCarbVal >= 220.0) {
                alerts.add(ClinicalAlertDTO.builder()
                        .code("DIABETES")
                        .category("CONDITION")
                        .severity("HIGH")
                        .presenceType("DOSE_EXCEEDED")
                        .triggerFoodName(triggerFoodNames.get("DIABETES"))
                        .title("Tiểu đường: Tải đường huyết (GL) cao")
                        .message("Bữa ăn có tải đường huyết GL ≈ " + Math.round(glVal)
                                + " (ngưỡng an toàn < 20). Nên giảm khẩu phần xuống 50–75% và ăn kèm rau xanh trước.")
                        .metricSummary("GL ≈ " + Math.round(glVal) + " • Carb bữa " + mealCarb.setScale(0, RoundingMode.HALF_UP) + "g (Ngày: " + projectedDailyCarb.setScale(0, RoundingMode.HALF_UP) + "g)")
                        .build());
            } else if (glVal >= 11.0 || mealConditionTags.contains("DIABETES")) {
                alerts.add(ClinicalAlertDTO.builder()
                        .code("DIABETES")
                        .category("CONDITION")
                        .severity("MODERATE")
                        .presenceType("CONDITION_RISK")
                        .triggerFoodName(triggerFoodNames.get("DIABETES"))
                        .title("Tiểu đường: Lưu ý kiểm soát tinh bột")
                        .message("Bữa ăn có tải đường huyết trung bình (GL ≈ " + Math.round(glVal)
                                + "). Nên ăn chậm và kết hợp đạm/chất xơ để tránh tăng đường huyết sau ăn.")
                        .metricSummary("GL ≈ " + Math.round(glVal) + " • Carb bữa " + mealCarb.setScale(0, RoundingMode.HALF_UP) + "g")
                        .build());
            }
        }

        // GOUT: Dose-aware Purine mg (>= 150mg HIGH, 85..149mg MODERATE)
        if (userConditions.contains("GOUT")) {
            double purineVal = mealPurine.doubleValue();
            if (purineVal >= 150.0) {
                alerts.add(ClinicalAlertDTO.builder()
                        .code("GOUT")
                        .category("CONDITION")
                        .severity("HIGH")
                        .presenceType("DOSE_EXCEEDED")
                        .triggerFoodName(triggerFoodNames.get("GOUT"))
                        .title("Bệnh Gout: Lượng Purin bữa ăn cao")
                        .message("Khẩu phần hiện tại ước tính chứa ~" + Math.round(purineVal)
                                + " mg Purin (vượt ngưỡng khuyến nghị 150 mg/bữa), dễ kích phát cơn Gout cấp. Nên giảm khẩu phần & uống thêm nước.")
                        .metricSummary("Purin ước tính ≈ " + Math.round(purineVal) + " mg")
                        .build());
            } else if (purineVal >= 85.0 || mealConditionTags.contains("GOUT")) {
                alerts.add(ClinicalAlertDTO.builder()
                        .code("GOUT")
                        .category("CONDITION")
                        .severity("MODERATE")
                        .presenceType("CONDITION_RISK")
                        .triggerFoodName(triggerFoodNames.get("GOUT"))
                        .title("Bệnh Gout: Lưu ý nguồn Purin trung bình")
                        .message("Món ăn chứa khoảng " + Math.round(purineVal)
                                + " mg Purin — không nên dùng thêm nội tạng, hải sản hay bia rượu trong cùng ngày.")
                        .metricSummary("Purin ước tính ≈ " + Math.round(purineVal) + " mg")
                        .build());
            }
        }

        // HYPERTENSION: Dose-aware Sodium mg (>= 700mg/meal or >= 2000mg/day HIGH, 450..699mg MODERATE)
        if (userConditions.contains("HYPERTENSION")) {
            double naVal = mealSodium.doubleValue();
            double dailyNaVal = projectedDailySodium.doubleValue();
            if (naVal >= 700.0 || dailyNaVal >= 2000.0) {
                alerts.add(ClinicalAlertDTO.builder()
                        .code("HYPERTENSION")
                        .category("CONDITION")
                        .severity("HIGH")
                        .presenceType("DOSE_EXCEEDED")
                        .triggerFoodName(triggerFoodNames.get("HYPERTENSION"))
                        .title("Cao huyết áp: Hàm lượng Natri cao")
                        .message("Bữa ăn ước tính chứa ~" + Math.round(naVal)
                                + " mg Natri. Hạn chế húp hết nước lèo, giảm nước mắm/mắm chấm để giữ tổng Natri ngày dưới 2.000 mg.")
                        .metricSummary("Natri bữa ≈ " + Math.round(naVal) + " mg (Ngày: " + Math.round(dailyNaVal) + " / 2.000 mg)")
                        .build());
            } else if (naVal >= 450.0 || mealConditionTags.contains("HYPERTENSION")) {
                alerts.add(ClinicalAlertDTO.builder()
                        .code("HYPERTENSION")
                        .category("CONDITION")
                        .severity("MODERATE")
                        .presenceType("CONDITION_RISK")
                        .triggerFoodName(triggerFoodNames.get("HYPERTENSION"))
                        .title("Cao huyết áp: Lưu ý lượng muối/nước chấm")
                        .message("Món có lượng Natri trung bình (~" + Math.round(naVal)
                                + " mg). Nên chấm nhẹ tay và bổ sung rau củ giàu Kali.")
                        .metricSummary("Natri bữa ≈ " + Math.round(naVal) + " mg")
                        .build());
            }
        }

        // DYSLIPIDEMIA: Saturated fat (>= 8g or total fat >= 25g HIGH, >= 5g MODERATE)
        if (userConditions.contains("DYSLIPIDEMIA")) {
            double satFatVal = mealSatFat.doubleValue();
            double totalFatVal = mealFat.doubleValue();
            if (satFatVal >= 8.0 || totalFatVal >= 25.0) {
                alerts.add(ClinicalAlertDTO.builder()
                        .code("DYSLIPIDEMIA")
                        .category("CONDITION")
                        .severity("HIGH")
                        .presenceType("DOSE_EXCEEDED")
                        .triggerFoodName(triggerFoodNames.get("DYSLIPIDEMIA"))
                        .title("Mỡ máu cao: Nhiều chất béo bão hòa")
                        .message("Khẩu phần chứa khoảng " + mealSatFat.setScale(1, RoundingMode.HALF_UP)
                                + "g chất béo bão hòa (tổng chất béo " + mealFat.setScale(0, RoundingMode.HALF_UP)
                                + "g). Nên bỏ da/mỡ và giảm khẩu phần đồ chiên quay.")
                        .metricSummary("Béo bão hòa ≈ " + mealSatFat.setScale(1, RoundingMode.HALF_UP) + "g • Tổng béo " + mealFat.setScale(0, RoundingMode.HALF_UP) + "g")
                        .build());
            } else if (satFatVal >= 5.0 || mealConditionTags.contains("DYSLIPIDEMIA")) {
                alerts.add(ClinicalAlertDTO.builder()
                        .code("DYSLIPIDEMIA")
                        .category("CONDITION")
                        .severity("MODERATE")
                        .presenceType("CONDITION_RISK")
                        .triggerFoodName(triggerFoodNames.get("DYSLIPIDEMIA"))
                        .title("Mỡ máu cao: Lưu ý chất béo")
                        .message("Ưu tiên phần nạc và hạn chế dầu mỡ chiên đi chiên lại.")
                        .metricSummary("Béo bão hòa ≈ " + mealSatFat.setScale(1, RoundingMode.HALF_UP) + "g")
                        .build());
            }
        }

        // GASTRITIS: Spicy / acidic / heavy fried dishes flagged in DB or AI
        if (userConditions.contains("GASTRITIS") && mealConditionTags.contains("GASTRITIS")) {
            alerts.add(ClinicalAlertDTO.builder()
                    .code("GASTRITIS")
                    .category("CONDITION")
                    .severity("MODERATE")
                    .presenceType("CONDITION_RISK")
                    .triggerFoodName(triggerFoodNames.get("GASTRITIS"))
                    .title("Đau dạ dày: Món cay, chua hoặc nhiều dầu mỡ")
                    .message("Món ăn có tính cay/chua hoặc gia vị mạnh dễ kích thích niêm mạc dạ dày — nên giảm sa tế, ớt, tiêu và không ăn khi quá đói.")
                    .metricSummary("Kích thích niêm mạc")
                    .build());
        }
    }

    private static boolean hasAllergenCoverage(Collection<FoodAllergenDetailDTO> existing, String candidateTag) {
        for (FoodAllergenDetailDTO d : existing) {
            if (d.getAllergenCode().equalsIgnoreCase(candidateTag)) {
                return true;
            }
            // If specific crustacean/fish/mollusk profile already exists, don't duplicate generic SEAFOOD row
            if ("SEAFOOD".equalsIgnoreCase(candidateTag) && SEAFOOD_SUBTYPES.contains(d.getAllergenCode().toUpperCase(Locale.ROOT))) {
                return true;
            }
        }
        return false;
    }

    private static String normalizePresence(String raw) {
        if (raw == null || raw.isBlank()) return "CONTAINS";
        String up = raw.trim().toUpperCase(Locale.ROOT);
        if ("HIDDEN_SAUCE".equals(up) || "MAY_CONTAIN".equals(up) || "CONTAINS".equals(up)) {
            return up;
        }
        return "CONTAINS";
    }

    private static int severityRank(String severity) {
        if ("CRITICAL".equals(severity)) return 0;
        if ("HIGH".equals(severity)) return 1;
        if ("MODERATE".equals(severity)) return 2;
        return 3;
    }

    private static String computeOverallRiskLevel(List<ClinicalAlertDTO> alerts, boolean hasCriticalAllergy) {
        if (hasCriticalAllergy) return "CRITICAL";
        for (ClinicalAlertDTO a : alerts) {
            if ("CRITICAL".equals(a.getSeverity())) return "CRITICAL";
        }
        for (ClinicalAlertDTO a : alerts) {
            if ("HIGH".equals(a.getSeverity())) return "WARNING";
        }
        if (!alerts.isEmpty()) return "CAUTION";
        return "SAFE";
    }
}
