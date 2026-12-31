package com.dishcover.recipe.service;

import com.dishcover.common.ingredient.IngredientCatalog;
import com.dishcover.recipe.image.RecipeImageStorage;
import com.dishcover.common.ingredient.IngredientWeights;
import com.dishcover.common.nutrition.NutritionIngredientLine;
import com.dishcover.common.nutrition.RecipeNutrition;
import com.dishcover.common.nutrition.RecipeNutritionCalculator;
import com.dishcover.common.text.VietnameseTextNormalizer;
import com.dishcover.recipe.dto.RecipeDtos.CreateRecipeRequest;
import com.dishcover.recipe.dto.RecipeDtos.NutritionResponse;
import com.dishcover.recipe.dto.RecipeDtos.RecipeDetailResponse;
import com.dishcover.recipe.dto.RecipeDtos.RecipeIngredientRequest;
import com.dishcover.recipe.dto.RecipeDtos.RecipeIngredientResponse;
import com.dishcover.recipe.dto.RecipeDtos.RecipeScoringResponse;
import com.dishcover.recipe.dto.RecipeDtos.RecipeSourceResponse;
import com.dishcover.recipe.dto.RecipeDtos.RecipeStepRequest;
import com.dishcover.recipe.dto.RecipeDtos.RecipeStepResponse;
import com.dishcover.recipe.dto.RecipeDtos.RecipeSummaryResponse;
import com.dishcover.recipe.dto.RecipeDtos.UpdateRecipeRequest;
import com.dishcover.recipe.entity.Recipe;
import com.dishcover.recipe.entity.RecipeIngredient;
import com.dishcover.recipe.entity.RecipeStep;
import com.dishcover.common.exception.ResourceNotFoundException;
import com.dishcover.recipe.repository.RecipeRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.security.SecureRandom;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Business rule đầy đủ ở specs/recipe-service.md mục 3.3: chuẩn hóa ingredient lúc ghi (KHÔNG tin
 * client gửi normalizedName), essential->weight tự tính (1.0/0.3, không nhận weight tùy ý từ client),
 * slug tự sinh nếu thiếu. KHÔNG gọi Matching Service — chưa tồn tại (xem spec mục 3.3).
 */
@Service
public class RecipeService {

    private final RecipeRepository repo;
    private final IngredientCatalog catalog;
    private final RecipeNutritionCalculator nutritionCalculator;
    private final RecipeIndexer indexer;
    private final RecipeImageStorage imageStorage;

    /**
     * @param repo                repository truy cập bảng {@code recipes}
     * @param catalog             catalog nguyên liệu chuẩn dùng để chuẩn hóa tên nguyên liệu client gửi lên
     * @param nutritionCalculator tính calo/macro mỗi khẩu phần từ ingredients+servings lúc ghi
     * @param indexer             index công thức vào vector search chạy nền (Giai đoạn B) sau khi lưu
     */
    public RecipeService(RecipeRepository repo, IngredientCatalog catalog,
                          RecipeNutritionCalculator nutritionCalculator, RecipeIndexer indexer,
                          RecipeImageStorage imageStorage) {
        this.repo = repo;
        this.catalog = catalog;
        this.nutritionCalculator = nutritionCalculator;
        this.indexer = indexer;
        this.imageStorage = imageStorage;
    }

    /**
     * Ghi anh len S3 roi gan URL vao cong thuc.
     *
     * Co y KHONG goi indexer o day: embedding dung ten/nguyen lieu/cac buoc de sinh vector, doi
     * moi anh khong lam thay doi noi dung van ban nen index lai la ton tien goi API vo ich.
     *
     * @param id          id cong thuc
     * @param bytes       noi dung anh
     * @param contentType content-type client gui len
     * @return cong thuc sau khi cap nhat imageUrl
     */
    public RecipeDetailResponse attachImage(String id, byte[] bytes, String contentType) {
        Recipe recipe = requireById(id);
        recipe.setImageUrl(imageStorage.store(id, bytes, contentType));
        return toDetail(write(List.of(recipe)).getFirst());
    }

    /**
     * Liệt kê công thức có phân trang, ưu tiên lọc theo từ khóa tên nếu có, kế đến tổ hợp
     * tag+độ khó, rồi từng điều kiện riêng lẻ, cuối cùng là liệt kê tất cả.
     *
     * @param tag         tag cần lọc, có thể null/rỗng
     * @param difficulty  độ khó cần lọc, có thể null/rỗng
     * @param query       từ khóa tên (sẽ được chuẩn hóa bỏ dấu trước khi so khớp), có thể null/rỗng
     * @param pageable    thông tin phân trang/sắp xếp
     * @return trang danh sách công thức dạng tóm tắt
     */
    public Page<RecipeSummaryResponse> list(String tag, String difficulty, String query, Pageable pageable) {
        pageable = stable(pageable);
        Page<Recipe> page;
        if (StringUtils.hasText(query)) {
            page = repo.findByNormalizedNameContaining(VietnameseTextNormalizer.normalize(query), pageable);
        } else if (StringUtils.hasText(tag) && StringUtils.hasText(difficulty)) {
            page = repo.findByTagAndDifficulty(tag, difficulty, pageable);
        } else if (StringUtils.hasText(tag)) {
            page = repo.findByTag(tag, pageable);
        } else if (StringUtils.hasText(difficulty)) {
            page = repo.findByDifficulty(difficulty, pageable);
        } else {
            page = repo.findAll(pageable);
        }
        return page.map(this::toSummary);
    }

    /**
     * @param pageable thông tin phân trang
     * @return trang công thức kèm nguyên liệu, đủ dữ liệu cho Matching chấm điểm
     */
    public Page<RecipeScoringResponse> listWithIngredients(Pageable pageable) {
        return repo.findAll(stable(pageable)).map(r -> new RecipeScoringResponse(r.getId(), r.getName(), r.getSlug(),
                r.getImageUrl(), toIngredients(r), toNutrition(r), r.getTags(), r.getDietaryFlags(),
                r.getDishType(), r.getServings(), r.getVersion()));
    }

    /**
     * @param id id công thức
     * @return chi tiết công thức
     * @throws ResourceNotFoundException nếu không tìm thấy công thức với id chỉ định
     */
    public RecipeDetailResponse getOne(String id) {
        return toDetail(requireById(id));
    }

    /**
     * Tạo mới một công thức. Sinh id ngẫu nhiên (UUID), tự sinh slug từ tên nếu client không gửi,
     * chuẩn hóa từng nguyên liệu qua {@link IngredientCatalog#resolve} (không tin normalizedName
     * client gửi) và tự tính weight từ cờ essential (KHÔNG nhận weight tùy ý từ client).
     *
     * @param req payload tạo công thức
     * @return chi tiết công thức vừa tạo
     */
    public RecipeDetailResponse create(CreateRecipeRequest req, String bearerToken) {
        String id = UUID.randomUUID().toString();
        String slug = StringUtils.hasText(req.slug()) ? req.slug() : generateSlug(req.name());
        List<RecipeIngredient> ingredients = toEntityIngredients(req.ingredients());
        Integer servings = req.servings();
        Recipe recipe = new Recipe(
                id, req.name(), slug, req.cookTimeMinutes(), req.difficulty(),
                req.tags(), req.dietaryFlags(),
                ingredients, toEntitySteps(req.steps()),
                servings, computeNutrition(ingredients, servings),
                req.imageUrl(), req.videoUrl(), Instant.now());
        recipe.setNormalizedName(VietnameseTextNormalizer.normalize(req.name()));
        recipe.setDishType(req.dishType());
        Recipe saved = write(List.of(recipe)).getFirst();
        indexer.indexAsync(bearerToken, saved);
        return toDetail(saved);
    }

    /**
     * Cập nhật một phần công thức — chỉ áp field nào client thực sự gửi (khác null). Nguyên liệu
     * gửi lên (nếu có) được chuẩn hóa lại toàn bộ giống như lúc tạo mới.
     *
     * @param id  id công thức cần cập nhật
     * @param req payload chứa các field cần thay đổi
     * @return chi tiết công thức sau khi cập nhật
     * @throws ResourceNotFoundException nếu không tìm thấy công thức với id chỉ định
     */
    public RecipeDetailResponse update(String id, UpdateRecipeRequest req, String bearerToken) {
        Recipe recipe = requireById(id);
        if (req.name() != null) {
            recipe.setName(req.name());
            recipe.setNormalizedName(VietnameseTextNormalizer.normalize(req.name()));
        }
        if (req.cookTimeMinutes() != null) {
            recipe.setCookTimeMinutes(req.cookTimeMinutes());
        }
        if (req.difficulty() != null) {
            recipe.setDifficulty(req.difficulty());
        }
        if (req.dishType() != null) {
            recipe.setDishType(req.dishType());
        }
        if (req.tags() != null) {
            recipe.setTags(req.tags());
        }
        if (req.dietaryFlags() != null) {
            recipe.setDietaryFlags(req.dietaryFlags());
        }
        if (req.ingredients() != null) {
            recipe.setIngredients(toEntityIngredients(req.ingredients()));
        }
        if (req.steps() != null) {
            recipe.setSteps(toEntitySteps(req.steps()));
        }
        if (req.servings() != null) {
            recipe.setServings(req.servings());
        }
        if (req.imageUrl() != null) {
            recipe.setImageUrl(req.imageUrl());
        }
        if (req.videoUrl() != null) {
            recipe.setVideoUrl(req.videoUrl());
        }
        // Tính lại nutrition mỗi lần update (kể cả khi chỉ đổi field không liên quan) — đơn giản hơn
        // theo dõi "ingredients hoặc servings có đổi không", chi phí tính không đáng kể ở quy mô 1 công thức.
        recipe.setNutrition(computeNutrition(recipe.getIngredients(), recipe.getServings()));
        Recipe saved = write(List.of(recipe)).getFirst();
        indexer.indexAsync(bearerToken, saved); // luôn re-index -- văn bản đại diện có thể đổi dù chỉ sửa field khác
        return toDetail(saved);
    }

    /**
     * Xóa một công thức theo id.
     *
     * @param id id công thức cần xóa
     * @throws ResourceNotFoundException nếu không tìm thấy công thức với id chỉ định
     */
    public void delete(String id) {
        if (!repo.existsById(id)) {
            throw new ResourceNotFoundException("Không tìm thấy công thức id=" + id);
        }
        repo.deleteById(id);
    }

    /**
     * Nạp công thức có sẵn mã và nguyên liệu đã chuẩn hóa (dữ liệu mẫu). Calo có sẵn thì giữ, thiếu
     * thì tính. Không gọi indexer vì lúc này không có token của ai.
     *
     * <p>Món chưa có thì thêm. Món đã có chỉ bị thay khi catalogVersion trong dữ liệu mẫu khác bản đang
     * lưu, nên nạp lại cùng phiên bản không đè lên chỉnh sửa của admin.
     *
     * @param recipes công thức cần nạp
     * @return số món đã thêm hoặc thay
     */
    public int importAll(List<Recipe> recipes) {
        recipes.stream().filter(r -> r.getNutrition() == null)
                .forEach(r -> r.setNutrition(computeNutrition(r.getIngredients(), r.getServings())));
        Map<String, Recipe> stored = repo.findAllById(recipes.stream().map(Recipe::getId).toList()).stream()
                .collect(Collectors.toMap(Recipe::getId, Function.identity()));
        List<Recipe> changed = new ArrayList<>();
        for (Recipe recipe : recipes) {
            Recipe old = stored.get(recipe.getId());
            if (old == null) {
                changed.add(recipe);
            } else if (recipe.getCatalogVersion() != null
                    && !recipe.getCatalogVersion().equals(old.getCatalogVersion())) {
                old.upgradeTo(recipe);
                changed.add(old);
            }
        }
        write(changed);
        return changed.size();
    }

    // ---- helpers ----

    /** Postgres không hứa thứ tự dòng: thiếu tiêu chí cuối thì các trang có thể trùng hoặc sót món. */
    private static Pageable stable(Pageable pageable) {
        return PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(),
                pageable.getSort().and(Sort.by("id")));
    }

    /** Nơi duy nhất ghi công thức xuống database. */
    private List<Recipe> write(List<Recipe> recipes) {
        return repo.saveAll(recipes);
    }

    private Recipe requireById(String id) {
        return repo.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy công thức id=" + id));
    }

    private List<RecipeIngredient> toEntityIngredients(List<RecipeIngredientRequest> reqs) {
        return reqs.stream().map(r -> new RecipeIngredient(
                generateIngredientId(r.name()),
                r.name(),
                catalog.resolve(r.name()),
                r.amount(),
                r.unit(),
                r.essential(),
                r.essential() ? IngredientWeights.ESSENTIAL : IngredientWeights.OPTIONAL
        )).toList();
    }

    private List<RecipeStep> toEntitySteps(List<RecipeStepRequest> reqs) {
        return reqs.stream()
                .map(r -> new RecipeStep(r.order(), r.title(), r.content(),
                        r.durationMinutes() != null ? r.durationMinutes() : 0))
                .toList();
    }

    private String generateSlug(String name) {
        return VietnameseTextNormalizer.normalize(name).replace(' ', '-');
    }

    private String generateIngredientId(String name) {
        return "ing_" + VietnameseTextNormalizer.normalize(name).replace(' ', '_');
    }

    /** @return calo/macro mỗi khẩu phần, null khi chưa biết khẩu phần */
    private RecipeNutrition computeNutrition(List<RecipeIngredient> ingredients, Integer servings) {
        if (servings == null) {
            return null;
        }
        List<NutritionIngredientLine> lines = ingredients.stream()
                .map(i -> new NutritionIngredientLine(i.normalizedName(), i.amount(), i.unit()))
                .toList();
        return nutritionCalculator.calculate(lines, servings);
    }

    private RecipeSummaryResponse toSummary(Recipe r) {
        return new RecipeSummaryResponse(r.getId(), r.getName(), r.getSlug(), r.getCookTimeMinutes(),
                r.getDifficulty(), r.getTags(), r.getImageUrl(), r.getDishType(), r.getServings());
    }

    private List<RecipeIngredientResponse> toIngredients(Recipe r) {
        return r.getIngredients().stream()
                .map(i -> new RecipeIngredientResponse(
                        i.name(), i.normalizedName(), i.amount(), i.unit(), i.essential(), i.weight()))
                .toList();
    }

    private NutritionResponse toNutrition(Recipe r) {
        RecipeNutrition n = r.getNutrition();
        return n == null ? null
                : new NutritionResponse(n.caloriesPerServing(), n.proteinPerServing(),
                        n.carbPerServing(), n.fatPerServing(), n.incomplete());
    }

    private List<RecipeSourceResponse> toSources(Recipe r) {
        return r.getSources() == null ? List.of() : r.getSources().stream()
                .map(s -> new RecipeSourceResponse(s.title(), s.url(), s.accessedAt()))
                .toList();
    }

    private RecipeDetailResponse toDetail(Recipe r) {
        List<RecipeStepResponse> steps = r.getSteps().stream()
                .map(s -> new RecipeStepResponse(s.order(), s.title(), s.content(), s.durationMinutes()))
                .toList();
        return new RecipeDetailResponse(r.getId(), r.getName(), r.getSlug(), r.getCookTimeMinutes(),
                r.getDifficulty(), r.getTags(), r.getDietaryFlags(), toIngredients(r), steps,
                r.getServings(), toNutrition(r),
                r.getImageUrl(), r.getVideoUrl(), r.getDishType(),
                r.getPrepTimeMinutes(), r.getCookingTimeMinutes(), toSources(r), r.getSourceNote(),
                r.getCatalogVersion());
    }
}
