package com.dishcover.recipe.seed;

import com.dishcover.common.nutrition.RecipeNutrition;
import com.dishcover.common.text.VietnameseTextNormalizer;
import com.dishcover.recipe.entity.DishType;
import com.dishcover.recipe.entity.Recipe;
import com.dishcover.recipe.entity.RecipeIngredient;
import com.dishcover.recipe.entity.RecipeStep;
import com.dishcover.recipe.repository.RecipeRepository;
import com.dishcover.recipe.service.RecipeService;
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
 * Nạp công thức mẫu từ {@code classpath:seed/*.json}. Chỉ chạy khi bật profile "seed" và khi chưa có
 * công thức nào, nên sửa file seed không cập nhật dữ liệu đã nạp.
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
            .build();

    private final RecipeRepository repo;
    private final RecipeService service;

    /**
     * @param repo    dùng để biết đã có công thức nào chưa
     * @param service đường ghi chung với API
     */
    public RecipeSeeder(RecipeRepository repo, RecipeService service) {
        this.repo = repo;
        this.service = service;
    }

    @Override
    public void run(String... args) throws IOException {
        long existing = repo.count();
        if (existing > 0) {
            log.info("Đã có {} công thức, bỏ qua seed.", existing);
            return;
        }
        List<Recipe> recipes = loadAll();
        service.importAll(recipes);
        log.info("Đã seed {} công thức.", recipes.size());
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

    private record SeedRecipe(
            @JsonProperty("_id") String id, String name, String slug, int cookTimeMinutes, String difficulty,
            List<String> tags, List<String> dietaryFlags, List<RecipeIngredient> ingredients,
            List<RecipeStep> steps, Integer servings, RecipeNutrition nutrition,
            String imageUrl, String videoUrl, Instant createdAt, DishType dishType
    ) {
        Recipe toRecipe() {
            Recipe recipe = new Recipe(id, name, slug, cookTimeMinutes, difficulty, tags, dietaryFlags,
                    ingredients, steps, servings, nutrition, imageUrl, videoUrl, createdAt);
            recipe.setNormalizedName(VietnameseTextNormalizer.normalize(name));
            recipe.setDishType(dishType);
            return recipe;
        }
    }
}
