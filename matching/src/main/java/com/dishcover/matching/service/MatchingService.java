package com.dishcover.matching.service;

import com.dishcover.common.diet.DietProfile;
import com.dishcover.common.diet.DietSafety;
import com.dishcover.common.ingredient.IngredientCatalog;
import com.dishcover.common.ingredient.IngredientEntry;
import com.dishcover.common.nutrition.UnitConverter;
import com.dishcover.matching.client.DietaryPreferenceDto;
import com.dishcover.matching.client.InventoryClient;
import com.dishcover.matching.client.InventoryItemDto;
import com.dishcover.matching.client.RecipeClient;
import com.dishcover.matching.client.RecipeDetailDto;
import com.dishcover.matching.client.RecipeIngredientDto;
import com.dishcover.matching.client.UserClient;
import com.dishcover.matching.dto.MatchingDtos.IngredientAvailabilityResponse;
import com.dishcover.matching.dto.MatchingDtos.RecipeAvailabilityResponse;
import com.dishcover.matching.dto.MatchingDtos.RecipeMatchResponse;
import com.dishcover.matching.exception.ApiExceptions.DietProfileUnrecognizedException;
import com.dishcover.matching.scoring.MatchingContext;
import com.dishcover.matching.scoring.MatchingEngine;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/** Orchestration: gọi 3 service ngoài, chấm điểm, sort, trả top N (specs/matching-service.md mục 3.3). */
@Service
public class MatchingService {

    private static final int DEFAULT_TOP_N = 5;
    private static final int MAX_TOP_N = 20;

    private final InventoryClient inventoryClient;
    private final RecipeClient recipeClient;
    private final UserClient userClient;
    private final MatchingEngine engine;
    private final IngredientCatalog catalog;
    private final DietSafety dietSafety;

    /**
     * @param inventoryClient client gọi Inventory Service lấy nguyên liệu người dùng đang có
     * @param recipeClient client gọi Recipe Service lấy toàn bộ công thức kèm nguyên liệu
     * @param userClient client gọi User Service lấy nhóm dị ứng người dùng
     * @param engine engine chạy chuỗi {@link com.dishcover.matching.scoring.ScoringRule}
     * @param catalog từ điển nguyên liệu chuẩn hóa, dùng để resolve tên nguyên liệu tự do
     */
    public MatchingService(InventoryClient inventoryClient, RecipeClient recipeClient,
                            UserClient userClient, MatchingEngine engine, IngredientCatalog catalog) {
        this.inventoryClient = inventoryClient;
        this.recipeClient = recipeClient;
        this.userClient = userClient;
        this.engine = engine;
        this.catalog = catalog;
        this.dietSafety = new DietSafety(catalog);
    }

    /**
     * Gợi ý công thức theo tủ lạnh + hồ sơ dị ứng thật của người dùng đang đăng nhập: gọi Inventory/
     * User/Recipe Service, loại món không an toàn qua {@link DietSafety}, chấm điểm qua
     * {@link MatchingEngine}, sort giảm dần theo điểm rồi lấy top N.
     *
     * @param bearerToken header Authorization ("Bearer &lt;token&gt;") của người dùng đang gọi,
     *                    dùng để gọi tiếp Inventory/User Service
     * @param topN số lượng kết quả tối đa mong muốn; null dùng mặc định, luôn bị clamp trong
     *             khoảng [1, {@value #MAX_TOP_N}]
     * @return danh sách công thức phù hợp, sắp xếp giảm dần theo điểm số
     * @throws DietProfileUnrecognizedException nếu hồ sơ có dị ứng/chế độ ăn hệ thống không hiểu
     */
    public List<RecipeMatchResponse> suggest(String bearerToken, Integer topN) {
        int limit = clamp(topN);

        // B1. Gom dữ liệu từ 3 service (mỗi lời gọi có circuit breaker riêng):
        //     Inventory lỗi -> tủ lạnh rỗng (fail-open); User/Recipe lỗi -> 503 (fail-closed).
        List<InventoryItemDto> inventory = inventoryClient.getFreshItems(bearerToken);
        List<DietaryPreferenceDto> dietaryPreferences = userClient.getDietaryPreferences(bearerToken);
        DietProfile diet = toDietProfile(dietaryPreferences);
        if (!diet.unrecognized().isEmpty()) {
            throw new DietProfileUnrecognizedException(diet.unrecognized());
        }
        Set<String> preferredTags = extractPreferredTags(dietaryPreferences);
        Integer calorieTargetPerMeal = userClient.getCalorieTargetPerMeal(bearerToken);
        List<RecipeDetailDto> recipes = recipeClient.getAllRecipesWithIngredients();

        // B2. Dựng ngữ cảnh 1 lần, dùng chung cho mọi công thức (tập U, hạn dùng, calo, tag).
        MatchingContext ctx = buildContext(inventory, Set.of(), calorieTargetPerMeal, preferredTags);

        // B3. Bỏ món không an toàn với dị ứng/chế độ chay -> chấm điểm qua chuỗi rule -> sắp giảm
        //     dần -> cắt top N -> map ra DTO kèm nguyên liệu đã có/còn thiếu.
        return recipes.stream()
                .filter(r -> dietSafety.conflicts(diet, ingredientNames(r), r.dietaryFlags()).isEmpty())
                .map(r -> Map.entry(r, engine.score(r, ctx)))
                .filter(e -> e.getValue() > Double.NEGATIVE_INFINITY)
                .sorted(Map.Entry.<RecipeDetailDto, Double>comparingByValue().reversed())
                .limit(limit)
                .map(e -> toResponse(e.getKey(), e.getValue(), ctx))
                .toList();
    }

    /**
     * Chấm điểm theo 1 danh sách nguyên liệu tùy ý (không gắn với Inventory/User thật của ai) —
     * dùng cho RAG Service trích xuất nguyên liệu từ câu hỏi chat (specs/rag-service.md mục 1.1).
     * expiry rỗng + allergen rỗng khiến ExpiryBonusRule/AllergyFilterRule tự nhiên thành no-op,
     * KHÔNG đổi 1 dòng nào trong ScoringRule/MatchingEngine.
     *
     * @param rawIngredientNames tên nguyên liệu tự do (chưa chuẩn hóa), được resolve qua
     *                           {@link IngredientCatalog} trước khi đưa vào chấm điểm
     * @param topN số lượng kết quả tối đa mong muốn; null dùng mặc định, luôn bị clamp trong
     *             khoảng [1, {@value #MAX_TOP_N}]
     * @return danh sách công thức phù hợp, sắp xếp giảm dần theo điểm số
     */
    public List<RecipeMatchResponse> searchByIngredients(List<String> rawIngredientNames, Integer topN) {
        int limit = clamp(topN);
        Set<String> normalized = rawIngredientNames.stream()
                .map(catalog::resolve)
                .collect(Collectors.toSet());
        MatchingContext ctx = new MatchingContext(normalized, Map.of(), Set.of(), null, Set.of());
        List<RecipeDetailDto> recipes = recipeClient.getAllRecipesWithIngredients();

        return recipes.stream()
                .map(r -> Map.entry(r, engine.score(r, ctx)))
                .filter(e -> e.getValue() > Double.NEGATIVE_INFINITY)
                .sorted(Map.Entry.<RecipeDetailDto, Double>comparingByValue().reversed())
                .limit(limit)
                .map(e -> toResponse(e.getKey(), e.getValue(), ctx))
                .toList();
    }

    /**
     * So số lượng đủ/thiếu từng nguyên liệu của 1 công thức với tủ lạnh người dùng đang đăng nhập —
     * tái dùng {@link UnitConverter} (module common, đã dùng cho RecipeNutritionCalculator ở Recipe
     * Service) để quy đổi cả 2 vế (cần/có) sang gram trước khi so sánh, vì 1 nguyên liệu có thể nằm
     * trong nhiều lô (khác hạn dùng) với đơn vị khác nhau.
     *
     * @param recipeId    id công thức cần kiểm tra
     * @param bearerToken header Authorization của người dùng đang gọi, dùng để lấy tủ lạnh
     * @return so sánh đủ/thiếu cho từng nguyên liệu của công thức
     * @throws com.dishcover.common.exception.ResourceNotFoundException nếu không tìm thấy công thức
     */
    public RecipeAvailabilityResponse checkAvailability(String recipeId, String bearerToken) {
        RecipeDetailDto recipe = recipeClient.getRecipeById(recipeId);
        List<InventoryItemDto> inventory = inventoryClient.getFreshItems(bearerToken);
        Map<String, List<InventoryItemDto>> byNormalizedName = inventory.stream()
                .collect(Collectors.groupingBy(InventoryItemDto::normalizedName));

        List<IngredientAvailabilityResponse> lines = recipe.ingredients().stream()
                .map(ing -> toAvailability(ing, byNormalizedName.getOrDefault(ing.normalizedName(), List.of())))
                .toList();
        return new RecipeAvailabilityResponse(recipe.id(), recipe.name(), lines);
    }

    private IngredientAvailabilityResponse toAvailability(RecipeIngredientDto ing, List<InventoryItemDto> lots) {
        IngredientEntry entry = catalog.lookup(ing.normalizedName()).orElse(null);
        double availableGrams = lots.stream()
                .mapToDouble(lot -> UnitConverter.toGrams(lot.quantity(), lot.unit(), entry).orElse(0.0))
                .sum();

        Optional<Double> neededGramsOpt = UnitConverter.toGrams(ing.amount(), ing.unit(), entry);
        if (neededGramsOpt.isEmpty()) {
            // Không quy đổi được lượng cần (unit lạ, VD "chopped") -> chỉ biết có/không có, không so được số lượng
            String status = lots.isEmpty() ? "MISSING" : "UNKNOWN";
            return new IngredientAvailabilityResponse(ing.name(), ing.normalizedName(),
                    ing.amount(), ing.unit(), round1(availableGrams), status, null);
        }

        double neededGrams = neededGramsOpt.get();
        if (availableGrams >= neededGrams) {
            return new IngredientAvailabilityResponse(ing.name(), ing.normalizedName(),
                    ing.amount(), ing.unit(), round1(availableGrams), "SUFFICIENT", null);
        }
        if (availableGrams <= 0) {
            return new IngredientAvailabilityResponse(ing.name(), ing.normalizedName(),
                    ing.amount(), ing.unit(), round1(availableGrams), "MISSING", ing.amount());
        }
        // Quy đổi ngược phần thiếu (gram) về đúng đơn vị công thức đang dùng, dễ đọc hơn ("thiếu 1.5 quả")
        double perUnit = UnitConverter.gramsPerUnit(ing.unit(), entry).orElseThrow();
        double shortfall = (neededGrams - availableGrams) / perUnit;
        return new IngredientAvailabilityResponse(ing.name(), ing.normalizedName(),
                ing.amount(), ing.unit(), round1(availableGrams), "PARTIAL", round1(shortfall));
    }

    private static double round1(double v) {
        return Math.round(v * 10.0) / 10.0;
    }

    private MatchingContext buildContext(List<InventoryItemDto> inventory, Set<String> allergens,
                                          Integer calorieTargetPerMeal, Set<String> preferredTags) {
        Set<String> names = inventory.stream()
                .map(InventoryItemDto::normalizedName)
                .collect(Collectors.toSet());
        Map<String, LocalDate> expiry = inventory.stream()
                .filter(i -> i.expiryDate() != null)
                .collect(Collectors.toMap(InventoryItemDto::normalizedName, InventoryItemDto::expiryDate,
                        (first, second) -> first));
        return new MatchingContext(names, expiry, allergens, calorieTargetPerMeal, preferredTags);
    }

    private DietProfile toDietProfile(List<DietaryPreferenceDto> prefs) {
        return DietProfile.of(prefs.stream()
                .map(p -> new DietProfile.Preference(p.type(), p.value()))
                .toList(), catalog);
    }

    /** Tách tag định hướng ăn uống (type=TAG_PREFERENCE) từ hồ sơ ăn uống, cho TagPreferenceRule. */
    private static Set<String> extractPreferredTags(List<DietaryPreferenceDto> prefs) {
        return prefs.stream()
                .filter(p -> "TAG_PREFERENCE".equals(p.type()))
                .map(p -> p.value().toLowerCase(java.util.Locale.ROOT))
                .collect(Collectors.toSet());
    }

    private RecipeMatchResponse toResponse(RecipeDetailDto recipe, double score, MatchingContext ctx) {
        // So khớp bằng normalizedName (khoá không dấu), nhưng trả về client bằng name (tên hiển thị
        // có dấu) — trước đây trả nhầm normalizedName khiến FE hiện "Ca hoi" thay vì "Cá hồi".
        List<String> matched = recipe.ingredients().stream()
                .filter(i -> ctx.userNormalizedNames().contains(i.normalizedName()))
                .map(RecipeIngredientDto::name)
                .toList();
        List<String> missing = recipe.ingredients().stream()
                .filter(i -> !ctx.userNormalizedNames().contains(i.normalizedName()))
                .map(RecipeIngredientDto::name)
                .toList();
        return new RecipeMatchResponse(recipe.id(), recipe.name(), recipe.slug(), score,
                matched, missing, recipe.imageUrl(), ingredientNames(recipe), recipe.dietaryFlags());
    }

    private static List<String> ingredientNames(RecipeDetailDto recipe) {
        return recipe.ingredients().stream().map(RecipeIngredientDto::normalizedName).toList();
    }

    private int clamp(Integer topN) {
        if (topN == null) {
            return DEFAULT_TOP_N;
        }
        return Math.max(1, Math.min(topN, MAX_TOP_N));
    }
}
