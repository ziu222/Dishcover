package com.dishcover.matching.service;

import com.dishcover.common.ingredient.IngredientCatalog;
import com.dishcover.common.ingredient.IngredientEntry;
import com.dishcover.matching.client.InventoryClient;
import com.dishcover.matching.client.RecipeClient;
import com.dishcover.matching.client.UserClient;
import com.dishcover.matching.dto.MatchingDtos.IngredientAvailabilityResponse;
import com.dishcover.matching.dto.MatchingDtos.RecipeAvailabilityResponse;
import com.dishcover.matching.dto.MatchingDtos.RecipeMatchResponse;
import com.dishcover.matching.exception.ApiExceptions.DietProfileUnrecognizedException;
import com.dishcover.matching.scoring.EssentialWeightRule;
import com.dishcover.matching.scoring.ExpiryBonusRule;
import com.dishcover.matching.scoring.JaccardBaseRule;
import com.dishcover.matching.scoring.MatchingEngine;
import com.dishcover.matching.scoring.TagPreferenceRule;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/**
 * Không dùng Spring context — mỗi client tự có RestClient.Builder riêng, bind MockRestServiceServer
 * trực tiếp lên đó (không gọi Inventory/Recipe/User thật khi chạy mvn test, specs/matching-service.md mục 6).
 */
class MatchingServiceTest {

    private static final String RECIPES_URL = "http://recipe/recipes/with-ingredients?size=100&page=0";
    private static final String BEARER = "Bearer test-token";

    private MockRestServiceServer inventoryServer;
    private MockRestServiceServer recipeServer;
    private MockRestServiceServer userServer;

    private MatchingService buildService() {
        RestClient.Builder inventoryBuilder = RestClient.builder();
        inventoryServer = MockRestServiceServer.bindTo(inventoryBuilder).build();
        InventoryClient inventoryClient = new InventoryClient(inventoryBuilder, "http://inventory");

        RestClient.Builder recipeBuilder = RestClient.builder();
        recipeServer = MockRestServiceServer.bindTo(recipeBuilder).build();
        RecipeClient recipeClient = new RecipeClient(recipeBuilder, "http://recipe");

        RestClient.Builder userBuilder = RestClient.builder();
        userServer = MockRestServiceServer.bindTo(userBuilder).build();
        UserClient userClient = new UserClient(userBuilder, "http://user");

        IngredientCatalog catalog = new IngredientCatalog(List.of(
                IngredientEntry.basic("Trứng gà", "trung ga", List.of(), "dam_dong_vat", 21, "trung"),
                IngredientEntry.basic("Cà chua", "ca chua", List.of(), "rau_cu", 7, null),
                IngredientEntry.basic("Hành lá", "hanh la", List.of(), "rau_cu", 5, null),
                IngredientEntry.basic("Tôm", "tom", List.of(), "hai_san", 3, "hai_san")));
        MatchingEngine engine = new MatchingEngine(List.of(
                new JaccardBaseRule(), new EssentialWeightRule(), new ExpiryBonusRule(),
                new TagPreferenceRule()));

        return new MatchingService(inventoryClient, recipeClient, userClient, engine, catalog);
    }

    @Test
    void suggestScoresRanksAndExcludesAllergyViolations() {
        MatchingService service = buildService();

        inventoryServer.expect(requestTo("http://inventory/inventory/items"))
                .andExpect(header("Authorization", BEARER))
                .andRespond(withSuccess("""
                        [{"normalizedName":"trung ga","expiryDate":"%s","status":"FRESH"},
                         {"normalizedName":"sua tuoi","expiryDate":null,"status":"FRESH"},
                         {"normalizedName":"rau muong","expiryDate":null,"status":"FRESH"}]
                        """.formatted(LocalDate.now().plusDays(2)), MediaType.APPLICATION_JSON));

        userServer.expect(requestTo("http://user/users/me/dietary-preferences"))
                .andExpect(header("Authorization", BEARER))
                .andRespond(withSuccess("""
                        [{"id":1,"type":"ALLERGY","value":"hải sản"}]
                        """, MediaType.APPLICATION_JSON));
        userServer.expect(requestTo("http://user/users/me/calorie-goal"))
                .andExpect(header("Authorization", BEARER))
                .andRespond(withSuccess("", MediaType.APPLICATION_JSON));

        recipeServer.expect(requestTo(RECIPES_URL))
                .andRespond(withSuccess("""
                        {"content":[
                        {"id":"r1","name":"Trứng chiên cà chua","slug":"trung-chien-ca-chua","imageUrl":null,
                         "ingredients":[{"name":"trung ga","normalizedName":"trung ga","essential":true,"weight":1.0},
                                        {"name":"ca chua","normalizedName":"ca chua","essential":true,"weight":1.0},
                                        {"name":"hanh la","normalizedName":"hanh la","essential":false,"weight":0.3}]},
                        {"id":"r2","name":"Tôm rang me","slug":"tom-rang-me","imageUrl":null,
                         "ingredients":[{"name":"tom","normalizedName":"tom","essential":true,"weight":1.0}]}
                        ],"last":true}
                        """, MediaType.APPLICATION_JSON));

        List<RecipeMatchResponse> result = service.suggest(BEARER, 5);

        // r2 chứa "tom" thuộc allergenGroup "hai_san" mà user dị ứng -> bị loại hoàn toàn khỏi kết quả
        assertEquals(1, result.size());
        assertEquals("r1", result.get(0).recipeId());
        assertEquals(List.of("trung ga"), result.get(0).matchedIngredients());
        assertEquals(List.of("ca chua", "hanh la"), result.get(0).missingIngredients());
        assertEquals(0.2 * (0.5 / 1.3) + 0.5, result.get(0).score(), 1e-9);

        inventoryServer.verify();
        recipeServer.verify();
        userServer.verify();
    }

    @Test
    void suggestClampsTopNWithinBounds() {
        MatchingService service = buildService();

        inventoryServer.expect(requestTo("http://inventory/inventory/items"))
                .andRespond(withSuccess("[]", MediaType.APPLICATION_JSON));
        userServer.expect(requestTo("http://user/users/me/dietary-preferences"))
                .andRespond(withSuccess("[]", MediaType.APPLICATION_JSON));
        userServer.expect(requestTo("http://user/users/me/calorie-goal"))
                .andRespond(withSuccess("", MediaType.APPLICATION_JSON));
        recipeServer.expect(requestTo(RECIPES_URL))
                .andRespond(withSuccess("""
                        {"content":[],"last":true}
                        """, MediaType.APPLICATION_JSON));

        List<RecipeMatchResponse> result = service.suggest(BEARER, 999);
        assertEquals(0, result.size()); // không có recipe nào -> rỗng, không lỗi dù topN vượt MAX_TOP_N
    }

    @Test
    void searchByIngredientsScoresIgnoringExpiryAndAllergyEvenIfSameNameElsewhereIsRestricted() {
        MatchingService service = buildService();

        // Không gọi Inventory/User ở đây -- searchByIngredients không cần bearerToken/user nào cả.
        // r2 chứa "tom" -- allergenGroup "hai_san" -- nhưng searchByIngredients không biết
        // hồ sơ ăn uống của ai nên KHÔNG bị loại, khác hẳn suggest() ở test phía trên.
        recipeServer.expect(requestTo(RECIPES_URL))
                .andRespond(withSuccess("""
                        {"content":[
                        {"id":"r1","name":"Trứng chiên cà chua","slug":"trung-chien-ca-chua","imageUrl":null,
                         "ingredients":[{"normalizedName":"trung ga","essential":true,"weight":1.0},
                                        {"normalizedName":"ca chua","essential":true,"weight":1.0}]},
                        {"id":"r2","name":"Tôm rang me","slug":"tom-rang-me","imageUrl":null,
                         "ingredients":[{"normalizedName":"tom","essential":true,"weight":1.0}]}
                        ],"last":true}
                        """, MediaType.APPLICATION_JSON));

        List<RecipeMatchResponse> result = service.searchByIngredients(List.of("Trứng gà", "Tôm"), 5);

        assertEquals(2, result.size()); // cả 2 đều còn -- không biết người dùng là ai nên không lọc dị ứng
        // r2 (R={tom}, khớp trọn 1/1 nguyên liệu) xếp trên r1 (R={trung ga,ca chua}, chỉ khớp 1/2)
        assertEquals("r2", result.get(0).recipeId());
        assertEquals("r1", result.get(1).recipeId());

        recipeServer.verify();
    }

    @Test
    void matchResponseCarriesIngredientNamesAndFlags() {
        MatchingService service = buildService();
        recipeServer.expect(requestTo(RECIPES_URL))
                .andRespond(withSuccess("""
                        {"content":[
                        {"id":"r1","name":"Trứng chiên cà chua","slug":"trung-chien-ca-chua","imageUrl":null,
                         "ingredients":[{"name":"Trứng gà ta","normalizedName":"trung ga","essential":true,"weight":1.0},
                                        {"name":"Cà chua bi","normalizedName":"ca chua","essential":true,"weight":1.0}],
                         "dietaryFlags":["vegetarian"]}
                        ],"last":true}
                        """, MediaType.APPLICATION_JSON));

        RecipeMatchResponse result = service.searchByIngredients(List.of("Trứng gà"), 5).get(0);

        assertEquals(List.of("trung ga", "ca chua"), result.ingredientNames());
        assertEquals(List.of("vegetarian"), result.dietaryFlags());
    }

    /** Dựng tủ lạnh rỗng, hồ sơ và công thức cho trước rồi trả về id các món được gợi ý. */
    private List<String> suggestedIds(String preferencesJson, String recipesJson) {
        MatchingService service = buildService();
        inventoryServer.expect(requestTo("http://inventory/inventory/items"))
                .andRespond(withSuccess("[]", MediaType.APPLICATION_JSON));
        userServer.expect(requestTo("http://user/users/me/dietary-preferences"))
                .andRespond(withSuccess(preferencesJson, MediaType.APPLICATION_JSON));
        userServer.expect(requestTo("http://user/users/me/calorie-goal"))
                .andRespond(withSuccess("", MediaType.APPLICATION_JSON));
        recipeServer.expect(requestTo(RECIPES_URL))
                .andRespond(withSuccess("{\"content\":" + recipesJson + ",\"last\":true}", MediaType.APPLICATION_JSON));
        return service.suggest(BEARER, 5).stream().map(RecipeMatchResponse::recipeId).toList();
    }

    private static final String ONE_KNOWN_ONE_UNKNOWN_RECIPE = """
            [{"id":"r1","ingredients":[{"name":"Cà chua","normalizedName":"ca chua","essential":true,"weight":1.0}]},
             {"id":"r2","ingredients":[{"name":"Goat cheese","normalizedName":"goat cheese","essential":true,"weight":1.0}]}]
            """;

    @Test
    void suggestExcludesRecipeWithUnknownIngredientForAllergicUser() {
        assertEquals(List.of("r1"), suggestedIds("""
                [{"id":1,"type":"ALLERGY","value":"Sữa"}]
                """, ONE_KNOWN_ONE_UNKNOWN_RECIPE));
    }

    @Test
    void suggestKeepsUnknownIngredientWhenNoAllergy() {
        assertEquals(List.of("r1", "r2"), suggestedIds("[]", ONE_KNOWN_ONE_UNKNOWN_RECIPE));
    }

    @Test
    void suggestAppliesVegetarianDiet() {
        assertEquals(List.of("r1"), suggestedIds("""
                [{"id":1,"type":"DIET","value":"Ăn chay"}]
                """, """
                [{"id":"r1","ingredients":[{"name":"Cà chua","normalizedName":"ca chua","essential":true,"weight":1.0}],
                  "dietaryFlags":["vegetarian"]},
                 {"id":"r2","ingredients":[{"name":"Cà chua","normalizedName":"ca chua","essential":true,"weight":1.0}],
                  "dietaryFlags":null}]
                """));
    }

    /** Không nhận ra dị ứng đã khai thì không gợi ý, và không cần gọi Recipe Service. */
    @Test
    void suggestRejectsUnrecognizedAllergy() {
        MatchingService service = buildService();
        inventoryServer.expect(requestTo("http://inventory/inventory/items"))
                .andRespond(withSuccess("[]", MediaType.APPLICATION_JSON));
        userServer.expect(requestTo("http://user/users/me/dietary-preferences"))
                .andRespond(withSuccess("""
                        [{"id":1,"type":"ALLERGY","value":"tôm càng xanh"}]
                        """, MediaType.APPLICATION_JSON));

        DietProfileUnrecognizedException ex = assertThrows(DietProfileUnrecognizedException.class,
                () -> service.suggest(BEARER, 5));

        assertEquals("Hồ sơ ăn uống có mục chưa nhận ra: tôm càng xanh. Hãy xóa và chọn lại ở Tài khoản.",
                ex.getMessage());
        recipeServer.verify(); // không expect lời gọi nào
    }

    /** Sắp hết vẫn nấu được nên tính là có; đã hết thì tính là thiếu. */
    @Test
    void suggestTreatsLowAsAvailable() {
        MatchingService service = buildService();
        inventoryServer.expect(requestTo("http://inventory/inventory/items"))
                .andRespond(withSuccess("""
                        [{"normalizedName":"trung ga","status":"FRESH","level":"LOW"},
                         {"normalizedName":"ca chua","status":"USED","level":"OUT"}]
                        """, MediaType.APPLICATION_JSON));
        userServer.expect(requestTo("http://user/users/me/dietary-preferences"))
                .andRespond(withSuccess("[]", MediaType.APPLICATION_JSON));
        userServer.expect(requestTo("http://user/users/me/calorie-goal"))
                .andRespond(withSuccess("", MediaType.APPLICATION_JSON));
        recipeServer.expect(requestTo(RECIPES_URL))
                .andRespond(withSuccess("""
                        {"content":[{"id":"r1","ingredients":[
                          {"name":"Trứng gà","normalizedName":"trung ga","essential":true,"weight":1.0},
                          {"name":"Cà chua","normalizedName":"ca chua","essential":true,"weight":1.0}]}],"last":true}
                        """, MediaType.APPLICATION_JSON));

        RecipeMatchResponse result = service.suggest(BEARER, 5).get(0);

        assertEquals(List.of("Trứng gà"), result.matchedIngredients());
        assertEquals(List.of("Cà chua"), result.missingIngredients());
    }

    @Test
    void suggestRanksRecipeMatchingTagPreferenceHigher() {
        MatchingService service = buildService();

        inventoryServer.expect(requestTo("http://inventory/inventory/items"))
                .andRespond(withSuccess("""
                        [{"normalizedName":"trung ga","expiryDate":null,"status":"FRESH"}]
                        """, MediaType.APPLICATION_JSON));

        userServer.expect(requestTo("http://user/users/me/dietary-preferences"))
                .andExpect(header("Authorization", BEARER))
                .andRespond(withSuccess("""
                        [{"id":1,"type":"TAG_PREFERENCE","value":"vegetarian"}]
                        """, MediaType.APPLICATION_JSON));
        userServer.expect(requestTo("http://user/users/me/calorie-goal"))
                .andRespond(withSuccess("", MediaType.APPLICATION_JSON));

        // r1 và r2 khớp CÙNG 1 nguyên liệu (trung ga) -> điểm 5 rule đầu bằng nhau hệt nhau,
        // chỉ khác ở tags -> TagPreferenceRule là yếu tố duy nhất quyết định thứ hạng ở đây.
        recipeServer.expect(requestTo(RECIPES_URL))
                .andRespond(withSuccess("""
                        {"content":[
                        {"id":"r1","name":"Không chay","slug":"khong-chay","imageUrl":null,
                         "ingredients":[{"name":"trung ga","normalizedName":"trung ga","essential":true,"weight":1.0}],
                         "tags":["lunch"]},
                        {"id":"r2","name":"Món chay","slug":"mon-chay","imageUrl":null,
                         "ingredients":[{"name":"trung ga","normalizedName":"trung ga","essential":true,"weight":1.0}],
                         "tags":["vegetarian","lunch"]}
                        ],"last":true}
                        """, MediaType.APPLICATION_JSON));

        List<RecipeMatchResponse> result = service.suggest(BEARER, 5);

        assertEquals(2, result.size());
        assertEquals("r2", result.get(0).recipeId()); // có tag "vegetarian" khớp preference -> xếp trên
        assertEquals("r1", result.get(1).recipeId());

        userServer.verify();
        recipeServer.verify();
    }

    @Test
    void availabilityReturnsLevels() {
        MatchingService service = buildService();
        recipeServer.expect(requestTo("http://recipe/recipes/r1"))
                .andRespond(withSuccess("""
                        {"id":"r1","name":"Món test","slug":"mon-test","imageUrl":null,
                         "ingredients":[
                           {"name":"Trứng gà","normalizedName":"trung ga","amount":3,"unit":"quả","essential":true,"weight":1.0},
                           {"name":"Cà chua","normalizedName":"ca chua","essential":true,"weight":1.0},
                           {"name":"Muối","normalizedName":"muoi","essential":false,"weight":0.3},
                           {"name":"Hành lá","normalizedName":"hanh la","essential":false,"weight":0.3},
                           {"name":"Tỏi","normalizedName":"toi","essential":false,"weight":0.3}
                         ]}
                        """, MediaType.APPLICATION_JSON));
        inventoryServer.expect(requestTo("http://inventory/inventory/items"))
                .andExpect(header("Authorization", BEARER))
                .andRespond(withSuccess("""
                        [{"id":1,"normalizedName":"trung ga","status":"FRESH","level":"PLENTY"},
                         {"id":2,"normalizedName":"ca chua","status":"EXPIRING_SOON","level":"LOW"},
                         {"id":3,"normalizedName":"muoi","status":"USED","level":"OUT"},
                         {"id":4,"normalizedName":"hanh la","status":"EXPIRED","level":"PLENTY"}]
                        """, MediaType.APPLICATION_JSON));

        RecipeAvailabilityResponse result = service.checkAvailability("r1", BEARER);

        assertEquals(List.of("PLENTY", "LOW", "OUT", "OUT", "OUT"),
                result.ingredients().stream().map(IngredientAvailabilityResponse::level).toList());
        assertEquals(3.0, result.ingredients().get(0).neededAmount());
        assertEquals("quả", result.ingredients().get(0).neededUnit());
    }
}
