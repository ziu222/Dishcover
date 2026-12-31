package com.dishcover.recipe.seed;

import com.dishcover.common.nutrition.RecipeNutrition;
import com.dishcover.common.text.VietnameseTextNormalizer;
import com.dishcover.recipe.entity.DishType;
import com.dishcover.recipe.entity.Recipe;
import com.dishcover.recipe.entity.RecipeIngredient;
import com.dishcover.recipe.entity.RecipeSource;
import com.dishcover.recipe.entity.RecipeStep;
import com.dishcover.recipe.service.RecipeService;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.PropertyNamingStrategies.LowerCamelCaseStrategy;
import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;
import com.fasterxml.jackson.databind.json.JsonMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * Nạp công thức mẫu từ {@code classpath:seed/*.json}, chỉ chạy khi bật profile "seed". Thêm món còn thiếu
 * và thay món có catalog_version mới; muốn sửa món đã nạp thì phải đổi catalog_version trong file.
 */
@Component
@Profile("seed")
public class RecipeSeeder implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(RecipeSeeder.class);

    /** File seed dùng snake_case, riêng nutrition (chép từ API Spoonacular) dùng camelCase. */
    private static final JsonMapper MAPPER = JsonMapper.builder()
            .findAndAddModules()
            .propertyNamingStrategy(PropertyNamingStrategies.SNAKE_CASE)
            .addMixIn(RecipeNutrition.class, CamelCase.class)
            .addMixIn(RecipeStep.class, WithoutHeat.class)
            .build();

    private final RecipeService service;

    /**
     * @param service đường ghi chung với API
     */
    public RecipeSeeder(RecipeService service) {
        this.service = service;
    }

    @Override
    public void run(String... args) throws IOException {
        log.info("Đã thêm hoặc cập nhật {} công thức mẫu.", service.importAll(loadAll()));
    }

    private static List<Recipe> loadAll() throws IOException {
        List<Recipe> all = new ArrayList<>();
        for (Resource file : new PathMatchingResourcePatternResolver().getResources("classpath:seed/*.json")) {
            try (InputStream in = file.getInputStream()) {
                for (SeedRecipe seed : MAPPER.readValue(in, SeedRecipe[].class)) {
                    all.add(seed.toRecipe());
                }
            }
        }
        return all;
    }

    @JsonNaming(LowerCamelCaseStrategy.class)
    private interface CamelCase {
    }

    /** Mức lửa đã nằm trong nội dung bước nấu. */
    @JsonIgnoreProperties("heat")
    private interface WithoutHeat {
    }

    @JsonIgnoreProperties("nutrition_status")
    private record SeedRecipe(
            @JsonProperty("_id") String id, String name, String slug, int cookTimeMinutes, String difficulty,
            List<String> tags, List<String> dietaryFlags, List<RecipeIngredient> ingredients,
            List<RecipeStep> steps, Integer servings, RecipeNutrition nutrition,
            String imageUrl, String videoUrl, Instant createdAt, DishType dishType,
            Integer prepTimeMinutes, Integer cookingTimeMinutes, List<RecipeSource> sources, String sourceNote,
            String catalogVersion
    ) {
        Recipe toRecipe() {
            Recipe recipe = new Recipe(id, name, slug, cookTimeMinutes, difficulty, tags, dietaryFlags,
                    ingredients, steps, servings, nutrition, imageUrl, videoUrl, createdAt);
            recipe.setNormalizedName(VietnameseTextNormalizer.normalize(name));
            recipe.setDishType(dishType);
            recipe.setCatalogInfo(prepTimeMinutes, cookingTimeMinutes, sources, sourceNote, catalogVersion);
            return recipe;
        }
    }
}
