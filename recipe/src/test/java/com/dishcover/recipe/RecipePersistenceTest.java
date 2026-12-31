package com.dishcover.recipe;

import com.dishcover.recipe.dto.RecipeDtos.UpdateRecipeRequest;
import com.dishcover.recipe.entity.Recipe;
import com.dishcover.recipe.entity.RecipeSource;
import com.dishcover.recipe.exception.GlobalExceptionHandler;
import com.dishcover.recipe.repository.RecipeRepository;
import com.dishcover.recipe.seed.RecipeSeeder;
import com.dishcover.recipe.service.RecipeService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Sort;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

/** Lưu trữ trên Postgres thật, schema recipe_service_test. Mỗi test bắt đầu với bảng rỗng. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class RecipePersistenceTest {

    @Autowired
    MockMvc mvc;
    @Autowired
    ObjectMapper mapper;
    @Autowired
    RecipeRepository repo;
    @Autowired
    RecipeService service;
    @Autowired
    TransactionTemplate tx;

    @BeforeEach
    @AfterEach
    void emptyTable() {
        repo.deleteAll();
    }

    private void seed() throws Exception {
        new RecipeSeeder(service).run();
    }

    private UpdateRecipeRequest patch(String json) throws Exception {
        return mapper.readValue(json, UpdateRecipeRequest.class);
    }

    private static Recipe recipe(String id, String name) {
        Recipe recipe = new Recipe(id, name, id, 10, "EASY", List.of("thử"), List.of(), List.of(), List.of(),
                null, null, null, null, Instant.parse("2026-07-21T00:00:00Z"));
        recipe.setNormalizedName(id);
        return recipe;
    }

    @Test
    void seedLoadsEveryRecipeWithSameIds() throws Exception {
        Set<String> ids = new HashSet<>();
        for (var file : new PathMatchingResourcePatternResolver().getResources("classpath:seed/*.json")) {
            mapper.readTree(file.getInputStream()).forEach(r -> ids.add(r.get("_id").asText()));
        }
        seed();
        seed();
        assertThat(repo.count()).isEqualTo(ids.size());
        assertThat(repo.findAll()).extracting(Recipe::getId).containsExactlyInAnyOrderElementsOf(ids);
        assertThat(repo.countByCreatedAtAfter(Instant.now().minusSeconds(60))).isZero();
    }

    private static Recipe catalogRecipe(String name, String version, String imageUrl, String createdAt) {
        Recipe recipe = new Recipe("vn_a", name, "slug-" + version, 30, "EASY", List.of("món canh"),
                List.of("contains_soy"), List.of(), List.of(), 4, null, imageUrl, null, Instant.parse(createdAt));
        recipe.setNormalizedName("mon a");
        recipe.setCatalogInfo(20, 10, List.of(new RecipeSource("Trang nguồn", "https://example.com/a", "2026-12-30")),
                "Chuẩn hóa cho 4 người", version);
        return recipe;
    }

    /** Database đang chạy phải nhận được món mới mà không mất món người dùng tạo hay sửa. */
    @Test
    void seedAddsMissingRecipesAndKeepsTheRest() throws Exception {
        seed();
        long all = repo.count();
        repo.deleteById("vn_ca_kho_to");
        repo.save(recipe("cua_toi", "Món của tôi"));
        Recipe other = repo.findAll().stream().filter(r -> r.getCatalogVersion() == null
                && !r.getId().equals("cua_toi")).findFirst().orElseThrow();
        other.setName("Đã sửa tay");
        repo.save(other);
        seed();
        assertThat(repo.count()).isEqualTo(all + 1);
        assertThat(repo.existsById("vn_ca_kho_to")).isTrue();
        assertThat(repo.findById(other.getId()).orElseThrow().getName()).isEqualTo("Đã sửa tay");
        assertThat(repo.findById("cua_toi").orElseThrow().getVersion()).isZero();
    }

    @Test
    void newCatalogVersionReplacesContentButKeepsImageAndCreationDate() {
        service.importAll(List.of(catalogRecipe("Bản cũ", "v1", "/da-tai-len.webp", "2026-07-21T00:00:00Z")));
        Recipe newer = catalogRecipe("Bản mới", "v2", null, "2026-12-30T00:00:00Z");
        assertThat(service.importAll(List.of(newer))).isEqualTo(1);

        Recipe saved = repo.findById("vn_a").orElseThrow();
        assertThat(saved).usingRecursiveComparison()
                .ignoringFields("imageUrl", "createdAt", "updatedAt", "version", "nutrition").isEqualTo(newer);
        assertThat(saved.getVersion()).isEqualTo(1L);
        assertThat(saved.getImageUrl()).isEqualTo("/da-tai-len.webp");
        assertThat(saved.getCreatedAt()).isEqualTo(Instant.parse("2026-07-21T00:00:00Z"));
    }

    @Test
    void sameCatalogVersionKeepsLaterEdits() throws Exception {
        Recipe seed = catalogRecipe("Bản gốc", "v1", null, "2026-12-30T00:00:00Z");
        service.importAll(List.of(seed));
        service.update("vn_a", patch("{\"name\":\"Admin sửa\"}"), "Bearer x");
        assertThat(service.importAll(List.of(catalogRecipe("Bản gốc", "v1", null, "2026-12-30T00:00:00Z")))).isZero();
        assertThat(repo.findById("vn_a").orElseThrow().getName()).isEqualTo("Admin sửa");
    }

    @Test
    void detailReturnsTimesAndSources() throws Exception {
        service.importAll(List.of(catalogRecipe("Món a", "v1", null, "2026-12-30T00:00:00Z"), recipe("b", "Món b")));
        mvc.perform(get("/recipes/vn_a"))
                .andExpect(jsonPath("$.prepTimeMinutes").value(20))
                .andExpect(jsonPath("$.cookingTimeMinutes").value(10))
                .andExpect(jsonPath("$.sources[0].title").value("Trang nguồn"))
                .andExpect(jsonPath("$.sources[0].url").value("https://example.com/a"))
                .andExpect(jsonPath("$.sources[0].accessedAt").value("2026-12-30"))
                .andExpect(jsonPath("$.sourceNote").value("Chuẩn hóa cho 4 người"))
                .andExpect(jsonPath("$.catalogVersion").value("v1"));
        mvc.perform(get("/recipes/b")).andExpect(jsonPath("$.sources").isEmpty());
    }

    /** Nạp phải trọn vẹn hoặc không gì cả, không để lại danh sách thiếu món. */
    @Test
    void failedSeedLeavesTableEmpty() {
        assertThatThrownBy(() -> service.importAll(List.of(recipe("a", "Món a"), recipe("b", null))))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThat(repo.count()).isZero();
    }

    /** JSONB bị coi là đã đổi sau mỗi lần đọc thì mỗi lần đọc sinh một lần ghi. */
    @Test
    void readingDoesNotBumpVersion() throws Exception {
        seed();
        tx.executeWithoutResult(status -> repo.findAll().forEach(r -> r.getIngredients().size()));
        assertThat(repo.findAll()).extracting(Recipe::getVersion).containsOnly(0L);
    }

    @Test
    void updateBumpsVersionByOne() throws Exception {
        repo.save(recipe("a", "Món a"));
        Recipe before = repo.findById("a").orElseThrow();
        service.update("a", patch("{\"cookTimeMinutes\":30}"), "Bearer x");
        Recipe after = repo.findById("a").orElseThrow();
        assertThat(after.getVersion()).isEqualTo(before.getVersion() + 1);
        assertThat(after.getUpdatedAt()).isAfter(before.getUpdatedAt());
        assertThat(after.getCreatedAt()).isEqualTo(Instant.parse("2026-07-21T00:00:00Z"));
    }

    @Test
    void patchWithoutChangeKeepsVersion() throws Exception {
        seed();
        service.update("vn_thit_kho_tau", patch("{}"), "Bearer x");
        assertThat(repo.findById("vn_thit_kho_tau").orElseThrow().getVersion()).isZero();
    }

    /** Đổi tên hay ảnh không được bịa ra số dinh dưỡng, hoặc đè số thật của Spoonacular. */
    @Test
    void nutritionOnlyRecalculatedWhenIngredientsOrServingsChange() throws Exception {
        seed();
        var original = repo.findById("spoon_716406").orElseThrow().getNutrition();
        service.update("spoon_716406", patch("{\"name\":\"Tên mới\"}"), "Bearer x");
        service.update("vn_cha_gio", patch("{\"name\":\"Tên mới\"}"), "Bearer x");
        assertThat(repo.findById("spoon_716406").orElseThrow().getNutrition()).isEqualTo(original);
        assertThat(repo.findById("vn_cha_gio").orElseThrow().getNutrition()).isNull();

        service.update("vn_cha_gio", patch("{\"servings\":2}"), "Bearer x");
        assertThat(repo.findById("vn_cha_gio").orElseThrow().getNutrition()).isNotNull();
    }

    @Test
    void staleUpdateIsRejected() {
        repo.save(recipe("a", "Món a"));
        Recipe first = repo.findById("a").orElseThrow();
        Recipe second = repo.findById("a").orElseThrow();
        first.setCookTimeMinutes(20);
        repo.save(first);
        second.setCookTimeMinutes(30);
        assertThatThrownBy(() -> repo.save(second))
                .isInstanceOfSatisfying(ObjectOptimisticLockingFailureException.class, ex ->
                        assertThat(new GlobalExceptionHandler().handleStaleUpdate(ex).getStatusCode().value())
                                .isEqualTo(409));
        assertThat(repo.findById("a").orElseThrow().getCookTimeMinutes()).isEqualTo(20);
    }

    /** Matching ghép các trang này lại để chấm điểm: trùng hoặc sót là mất món. */
    @Test
    void pagesWithoutSortCoverEveryRecipeOnce() throws Exception {
        seed();
        for (Recipe r : repo.findAll().subList(0, 40)) { // sửa làm Postgres dời dòng đi chỗ khác
            r.setCookTimeMinutes(r.getCookTimeMinutes() + 1);
            repo.save(r);
        }
        List<String> all = repo.findAll(Sort.by("id")).stream().map(Recipe::getId).toList();
        for (String path : List.of("/recipes", "/recipes/with-ingredients")) {
            List<String> seen = new ArrayList<>();
            JsonNode page;
            int number = 0;
            do {
                page = mapper.readTree(mvc.perform(get(path + "?size=20&page=" + number++))
                        .andReturn().getResponse().getContentAsByteArray());
                page.get("content").forEach(r -> seen.add(r.get("id").asText()));
            } while (!page.get("last").asBoolean());
            assertThat(seen).as(path).containsExactlyElementsOf(all);
        }
    }
}
