package com.dishcover.recipe;

import com.dishcover.common.security.JwtService;
import com.dishcover.recipe.repository.RecipeRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.util.ArrayList;
import java.util.List;

import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Chạy trên Postgres thật, schema recipe_service_test riêng.
 * Mỗi test tự dọn recipe đã tạo ở @AfterEach — không giả định bảng rỗng.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class RecipeFlowIntegrationTest {

    private static final String SECRET = "test-secret-at-least-32-chars-long-000";

    @Autowired
    MockMvc mvc;
    @Autowired
    ObjectMapper mapper;
    @Autowired
    RecipeRepository repo;

    private final List<String> createdIds = new ArrayList<>();

    @AfterEach
    void cleanup() {
        createdIds.forEach(repo::deleteById);
        createdIds.clear();
    }

    /** Ghi công thức giờ là quyền ADMIN (docs/specs/admin-recipe-authorization.md). */
    private String auth() {
        return "Bearer " + new JwtService(SECRET, 120).issue(1L, "chef@test.com", "FREE", "ADMIN");
    }

    /** Token user thường — dùng cho các case xác nhận bị chặn 403 khi ghi. */
    private String authUser() {
        return "Bearer " + new JwtService(SECRET, 120).issue(2L, "user@test.com", "FREE", "USER");
    }

    private String createPayload(String name, String tag) {
        return """
                {"name":"%s","cookTimeMinutes":15,"difficulty":"EASY","tags":["%s"],
                 "ingredients":[
                   {"name":"Trứng gà","amount":2,"unit":"quả","essential":true},
                   {"name":"Hành lá","amount":1,"unit":"nhánh","essential":false}
                 ],
                 "steps":[{"order":1,"title":"Sơ chế","content":"Rửa sạch","durationMinutes":5}]}
                """.formatted(name, tag);
    }

    private String create(String name, String tag) throws Exception {
        String body = mvc.perform(post("/recipes")
                        .header("Authorization", auth())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createPayload(name, tag)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String id = mapper.readTree(body).get("id").asText();
        createdIds.add(id);
        return id;
    }

    /** Endpoint cho Matching chấm điểm: công khai, có nguyên liệu, không kèm các bước nấu. */
    @Test
    void listWithIngredientsReturnsScoringDataWithoutSteps() throws Exception {
        String id = create("Trứng chấm điểm", "scoring-test");
        JsonNode page;
        int number = 0;
        do { // trang xếp theo mã, mã ngẫu nhiên nên phải dò hết
            page = mapper.readTree(mvc.perform(get("/recipes/with-ingredients?size=100&page=" + number++))
                    .andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsByteArray());
            for (JsonNode recipe : page.get("content")) {
                if (recipe.get("id").asText().equals(id)) {
                    assertEquals("trung ga", recipe.get("ingredients").get(0).get("normalizedName").asText());
                    assertEquals("scoring-test", recipe.get("tags").get(0).asText());
                    assertEquals(0, recipe.get("version").asLong());
                    assertFalse(recipe.has("steps"));
                    assertTrue(recipe.has("dietaryFlags"));
                    return;
                }
            }
        } while (!page.get("last").asBoolean());
        fail("không thấy công thức vừa tạo");
    }

    @Test
    void listWithoutTokenReturns200() throws Exception {
        mvc.perform(get("/recipes")).andExpect(status().isOk());
    }

    /** size quá lớn phải bị chặn ở max-page-size (100) để tránh tải toàn bộ collection. */
    @Test
    void oversizedPageSizeIsCappedAt100() throws Exception {
        mvc.perform(get("/recipes").param("size", "100000"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pageable.pageSize").value(100));
    }

    @Test
    void createWithoutTokenReturns401() throws Exception {
        mvc.perform(post("/recipes")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createPayload("Món test", "tag-" + System.nanoTime())))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void createComputesWeightAndNormalizedNameFromEssentialFlag() throws Exception {
        String tag = "test-" + System.nanoTime();
        String body = mvc.perform(post("/recipes")
                        .header("Authorization", auth())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createPayload("Trứng chiên test " + tag, tag)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.ingredients[0].essential").value(true))
                .andExpect(jsonPath("$.ingredients[0].weight").value(1.0))
                .andExpect(jsonPath("$.ingredients[0].normalizedName").value("trung ga"))
                .andExpect(jsonPath("$.ingredients[1].essential").value(false))
                .andExpect(jsonPath("$.ingredients[1].weight").value(0.3))
                .andExpect(jsonPath("$.ingredients[1].normalizedName").value("hanh la"))
                .andExpect(jsonPath("$.slug").isNotEmpty())
                .andReturn().getResponse().getContentAsString();
        createdIds.add(mapper.readTree(body).get("id").asText());
    }

    @Test
    void getByIdReturnsFullDetailIncludingSteps() throws Exception {
        String tag = "test-" + System.nanoTime();
        String id = create("Món chi tiết " + tag, tag);

        mvc.perform(get("/recipes/" + id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.steps[0].title").value("Sơ chế"))
                .andExpect(jsonPath("$.ingredients.length()").value(2));
    }

    @Test
    void updateAppliesOnlyProvidedFields() throws Exception {
        String tag = "test-" + System.nanoTime();
        String id = create("Món sửa " + tag, tag);

        mvc.perform(patch("/recipes/" + id)
                        .header("Authorization", auth())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"cookTimeMinutes\":30}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cookTimeMinutes").value(30))
                .andExpect(jsonPath("$.difficulty").value("EASY")); // không gửi -> giữ nguyên
    }

    @Test
    void updateWithoutTokenReturns401() throws Exception {
        String tag = "test-" + System.nanoTime();
        String id = create("Món sửa 401 " + tag, tag);

        mvc.perform(patch("/recipes/" + id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"cookTimeMinutes\":30}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void deleteRemovesRecipe() throws Exception {
        String tag = "test-" + System.nanoTime();
        String id = create("Món xóa " + tag, tag);

        mvc.perform(delete("/recipes/" + id).header("Authorization", auth()))
                .andExpect(status().isNoContent());
        mvc.perform(get("/recipes/" + id)).andExpect(status().isNotFound());
        createdIds.remove(id); // đã xóa, không cần cleanup lại
    }

    @Test
    void deleteWithoutTokenReturns401() throws Exception {
        String tag = "test-" + System.nanoTime();
        String id = create("Món xóa 401 " + tag, tag);

        mvc.perform(delete("/recipes/" + id)).andExpect(status().isUnauthorized());
    }

    @Test
    void listFiltersByTagAndSupportsPagination() throws Exception {
        String tag = "test-filter-" + System.nanoTime();
        create("Món lọc A " + tag, tag);
        create("Món lọc B " + tag, tag);

        mvc.perform(get("/recipes").param("tag", tag).param("size", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].ingredients").doesNotExist()); // summary, không kèm ingredients
    }

    @Test
    void tagFilterMatchesPartIgnoringCaseAndTakesWildcardsLiterally() throws Exception {
        create("Món lọc tag", "Món Ý thử " + System.nanoTime());
        mvc.perform(get("/recipes").param("tag", "món ý thử")).andExpect(jsonPath("$.totalElements").value(1));
        mvc.perform(get("/recipes").param("tag", "món ý thử").param("difficulty", "EASY"))
                .andExpect(jsonPath("$.totalElements").value(1));
        mvc.perform(get("/recipes").param("tag", "món ý thử").param("difficulty", "HARD"))
                .andExpect(jsonPath("$.totalElements").value(0));
        for (String wildcard : List.of("%", "_", "m.n ý thử")) {
            mvc.perform(get("/recipes").param("tag", wildcard)).andExpect(jsonPath("$.totalElements").value(0));
        }
    }

    /** Giao diện đọc thẳng hai danh sách này, null làm hỏng màn công thức. */
    @Test
    void createWithoutTagsOrFlagsReturnsEmptyLists() throws Exception {
        String body = mvc.perform(post("/recipes")
                        .header("Authorization", auth())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createPayload("Món không nhãn", "x").replace("\"tags\":[\"x\"],", "")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.tags").isEmpty())
                .andExpect(jsonPath("$.dietaryFlags").isArray())
                .andReturn().getResponse().getContentAsString();
        createdIds.add(mapper.readTree(body).get("id").asText());
    }

    @Test
    void nameQueryWinsOverTag() throws Exception {
        create("Zeta lọc theo tên", "khac");
        mvc.perform(get("/recipes").param("q", "zêta").param("tag", "khong-co-tag-nay"))
                .andExpect(jsonPath("$.totalElements").value(1));
    }

    @Test
    void sortByUnknownFieldReturns400() throws Exception {
        mvc.perform(get("/recipes").param("sort", "khongco,asc")).andExpect(status().isBadRequest());
        mvc.perform(get("/recipes").param("sort", "name,desc")).andExpect(status().isOk());
    }

    @Test
    void createComputesNutritionFromIngredientsAndServings() throws Exception {
        String tag = "test-" + System.nanoTime();
        String payload = """
                {"name":"Trứng chiên calo test %s","cookTimeMinutes":15,"difficulty":"EASY","tags":["%s"],
                 "servings":2,
                 "ingredients":[
                   {"name":"Trứng gà","amount":4,"unit":"quả","essential":true}
                 ],
                 "steps":[{"order":1,"title":"Sơ chế","content":"Rửa sạch","durationMinutes":5}]}
                """.formatted(tag, tag);

        String body = mvc.perform(post("/recipes")
                        .header("Authorization", auth())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.servings").value(2))
                // 4 quả trứng * 50g = 200g -> 310 kcal, chia 2 khẩu phần = 155 kcal/khẩu phần
                .andExpect(jsonPath("$.nutrition.caloriesPerServing").value(155.0))
                .andExpect(jsonPath("$.nutrition.incomplete").value(false))
                .andReturn().getResponse().getContentAsString();
        createdIds.add(mapper.readTree(body).get("id").asText());
    }

    private String createWithDishType(String name, String dishType) throws Exception {
        return mvc.perform(post("/recipes")
                        .header("Authorization", auth())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createPayload(name, name).replaceFirst("\\{",
                                "{\"servings\":3,\"dishType\":\"" + dishType + "\",")))
                .andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
    }

    @Test
    void dishTypeAndServingsAppearInEveryAnswer() throws Exception {
        String name = "canh-" + System.nanoTime();
        String id = mapper.readTree(createWithDishType(name, "SOUP")).get("id").asText();
        createdIds.add(id);

        mvc.perform(get("/recipes/" + id)).andExpect(jsonPath("$.dishType").value("SOUP"));
        mvc.perform(get("/recipes").param("tag", name))
                .andExpect(jsonPath("$.content[0].dishType").value("SOUP"))
                .andExpect(jsonPath("$.content[0].servings").value(3));
        mvc.perform(get("/recipes/with-ingredients?size=100&page=" + (repo.count() - 1) / 100))
                .andExpect(jsonPath("$.content[?(@.id == '" + id + "')].dishType").value("SOUP"))
                .andExpect(jsonPath("$.content[?(@.id == '" + id + "')].servings").value(3));
    }

    @Test
    void dishTypeIsOptionalAndCanBeSetLater() throws Exception {
        String tag = "test-" + System.nanoTime();
        String id = create("Món chưa phân loại " + tag, tag);
        mvc.perform(get("/recipes/" + id)).andExpect(jsonPath("$.dishType").value(nullValue()));
        for (String body : List.of("{\"dishType\":\"MAIN\"}", "{\"cookTimeMinutes\":9}")) {
            mvc.perform(patch("/recipes/" + id)
                            .header("Authorization", auth())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.dishType").value("MAIN")); // lần hai không gửi -> giữ nguyên
        }
    }

    @Test
    void unknownDishTypeIsRejected() throws Exception {
        String bad = createWithDishType("Món loại lạ", "DESSERT");
        String broken = mvc.perform(post("/recipes")
                        .header("Authorization", auth())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{"))
                .andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        assertFalse(mapper.readTree(bad).has("id"));
        assertEquals(
                mapper.readTree(broken).get("code"), mapper.readTree(bad).get("code"));
    }

    /** Không biết nồi này mấy người ăn thì không được báo calo cả nồi thành calo một người. */
    @Test
    void createWithoutServingsLeavesNutritionEmpty() throws Exception {
        String tag = "test-" + System.nanoTime();
        String id = create("Món thiếu khẩu phần " + tag, tag);
        mvc.perform(get("/recipes/" + id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.servings").value(nullValue()))
                .andExpect(jsonPath("$.nutrition").value(nullValue()));
    }

    @Test
    void addingServingsComputesNutrition() throws Exception {
        String tag = "test-" + System.nanoTime();
        String id = create("Món bổ sung khẩu phần " + tag, tag);
        mvc.perform(patch("/recipes/" + id)
                        .header("Authorization", auth())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"servings\":2}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nutrition.caloriesPerServing").isNumber());
    }

    @Test
    void createRejectsEmptyIngredientsAndSteps() throws Exception {
        mvc.perform(post("/recipes")
                        .header("Authorization", auth())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Rỗng\",\"cookTimeMinutes\":5,\"difficulty\":\"EASY\","
                                + "\"ingredients\":[],\"steps\":[]}"))
                .andExpect(status().isUnprocessableEntity());
    }

    @Test
    void userThuongKhongTaoDuocCongThuc() throws Exception {
        mvc.perform(post("/recipes")
                        .header("Authorization", authUser())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createPayload("Món user thường tạo", "test")))
                .andExpect(status().isForbidden());
    }

    @Test
    void userThuongKhongSuaDuocCongThuc() throws Exception {
        String id = create("Món để thử sửa", "test");
        mvc.perform(patch("/recipes/" + id)
                        .header("Authorization", authUser())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Tên bị user thường đổi\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void userThuongKhongXoaDuocCongThuc() throws Exception {
        String id = create("Món để thử xóa", "test");
        mvc.perform(delete("/recipes/" + id).header("Authorization", authUser()))
                .andExpect(status().isForbidden());
    }

    @Test
    void docCongThucVanCongKhaiKhongCanDangNhap() throws Exception {
        String id = create("Món đọc công khai", "test");
        mvc.perform(get("/recipes/" + id)).andExpect(status().isOk());
        mvc.perform(get("/recipes")).andExpect(status().isOk());
    }
}
