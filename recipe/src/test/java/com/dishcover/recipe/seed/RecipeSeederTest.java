package com.dishcover.recipe.seed;

import com.dishcover.common.nutrition.RecipeNutrition;
import com.dishcover.common.nutrition.RecipeNutritionCalculator;
import com.dishcover.common.ingredient.IngredientCatalog;
import com.dishcover.recipe.entity.Recipe;
import com.dishcover.recipe.image.RecipeImageStorage;
import com.dishcover.recipe.repository.RecipeRepository;
import com.dishcover.recipe.service.RecipeIndexer;
import com.dishcover.recipe.service.RecipeService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.StreamSupport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/** Đối chiếu công thức RecipeSeeder ghi ra với chính các file seed. */
class RecipeSeederTest {

    private static final Map<String, JsonNode> files = new LinkedHashMap<>();
    private static final RecipeIndexer indexer = mock(RecipeIndexer.class);
    private static Map<String, Recipe> saved;

    @BeforeAll
    static void seed() throws Exception {
        ObjectMapper mapper = new ObjectMapper();
        for (var file : new PathMatchingResourcePatternResolver().getResources("classpath:seed/*.json")) {
            for (JsonNode recipe : mapper.readTree(file.getInputStream())) {
                assertThat(files.put(recipe.get("_id").asText(), recipe)).isNull();
            }
        }
        RecipeRepository repo = mock(RecipeRepository.class);
        seeder(repo).run();

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Iterable<Recipe>> captor = ArgumentCaptor.forClass(Iterable.class);
        verify(repo).saveAll(captor.capture());
        saved = StreamSupport.stream(captor.getValue().spliterator(), false)
                .collect(Collectors.toMap(Recipe::getId, Function.identity()));
    }

    private static RecipeSeeder seeder(RecipeRepository repo) {
        IngredientCatalog catalog = IngredientCatalog.loadDefault();
        return new RecipeSeeder(new RecipeService(repo, catalog, new RecipeNutritionCalculator(catalog),
                indexer, mock(RecipeImageStorage.class)));
    }

    @Test
    void loadsEverySeedRecipeOnceWithoutCallingAi() {
        assertThat(saved.keySet()).isEqualTo(files.keySet());
        verifyNoInteractions(indexer);
    }

    @Test
    void unknownServingsStayEmpty() {
        files.forEach((id, file) -> {
            if (!file.hasNonNull("servings")) {
                assertThat(saved.get(id).getServings()).as(id).isNull();
                assertThat(saved.get(id).getNutrition()).as(id).isNull();
            }
        });
    }

    /** Số của Spoonacular đáng tin hơn số tự tính, nên không được ghi đè. */
    @Test
    void nutritionFromFileIsKept() {
        JsonNode n = files.get("spoon_716406").get("nutrition");
        assertThat(saved.get("spoon_716406").getNutrition()).isEqualTo(new RecipeNutrition(
                n.get("caloriesPerServing").asDouble(), n.get("proteinPerServing").asDouble(),
                n.get("carbPerServing").asDouble(), n.get("fatPerServing").asDouble(),
                n.get("incomplete").asBoolean()));
    }

    /** Món Việt chưa có số dinh dưỡng đáng tin (nguyên liệu thiếu số, dầu chiên không ăn hết). */
    @Test
    void missingNutritionStaysEmpty() {
        assertThat(files.get("vn_cha_gio").get("nutrition_status").asText()).isEqualTo("not_calculated");
        assertThat(saved.get("vn_cha_gio").getServings()).isEqualTo(4);
        assertThat(saved.get("vn_cha_gio").getNutrition()).isNull();
        assertThat(saved.get("vn_cha_gio").getSources()).isNotEmpty();
    }

    @Test
    void ingredientValuesComeFromFile() {
        files.forEach((id, file) -> {
            var ingredients = saved.get(id).getIngredients();
            assertThat(ingredients).as(id).hasSameSizeAs(file.get("ingredients"));
            for (int i = 0; i < ingredients.size(); i++) {
                JsonNode expected = file.get("ingredients").get(i);
                assertThat(ingredients.get(i).ingredientId()).isEqualTo(expected.get("ingredient_id").asText());
                assertThat(ingredients.get(i).normalizedName()).isEqualTo(expected.get("normalized_name").asText());
                assertThat(ingredients.get(i).weight()).isEqualTo(expected.get("weight").asDouble());
            }
        });
    }

    /** Lấy giờ nạp thì 161 món mẫu bị tính là "món mới trong 7 ngày". */
    @Test
    void createdAtComesFromFile() {
        assertThat(saved.get("vn_thit_kho_tau").getCreatedAt()).isEqualTo(Instant.parse("2026-07-21T00:00:00Z"));
    }

    @Test
    void nameIsNormalizedForSearch() {
        assertThat(saved.get("vn_ca_kho_to").getNormalizedName()).isEqualTo("ca kho to");
    }
}
