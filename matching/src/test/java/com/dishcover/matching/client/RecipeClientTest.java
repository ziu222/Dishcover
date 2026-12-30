package com.dishcover.matching.client;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/**
 * Bug thật phát hiện lúc live-verify Stage 8 (2026-09-07, docs/specs/diet-direction-recommendation.md):
 * Recipe Service kẹp size về max-page-size=100 (recipe/application.yml) — client trước
 * đây chỉ lấy ĐÚNG 1 trang, bỏ sót mọi công thức ở trang sau khi tổng công thức > 100 (153 công thức thật lúc phát hiện, mất 53 cái — gần hết batch
 * Spoonacular Stage 7, seed SAU CÙNG nên rơi vào trang bị bỏ sót). Ảnh hưởng TOÀN BỘ
 * /matching/suggestions, không riêng gì TagPreferenceRule.
 */
class RecipeClientTest {

    private static final String URL = "http://recipe/recipes/with-ingredients?size=100&page=";

    /** Mỗi trang đúng 1 lời gọi: MockRestServiceServer báo lỗi nếu client gọi thêm URL nào khác. */
    @Test
    void getAllRecipesWithIngredientsFetchesEveryPageNotJustTheFirst() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        RecipeClient client = new RecipeClient(builder, "http://recipe");

        server.expect(requestTo(URL + 0))
                .andRespond(withSuccess("""
                        {"content":[
                          {"id":"r1","name":"r1","slug":"r1","imageUrl":null,"tags":["chay"],
                           "nutrition":{"caloriesPerServing":320.0},
                           "ingredients":[{"name":"Cà chua","normalizedName":"ca chua","essential":true,"weight":1.0}]},
                          {"id":"r2","name":"r2","slug":"r2","imageUrl":null,"ingredients":[]}
                        ],"last":false}
                        """, MediaType.APPLICATION_JSON));
        server.expect(requestTo(URL + 1))
                .andRespond(withSuccess("""
                        {"content":[{"id":"r3","name":"r3","slug":"r3","imageUrl":null,"ingredients":[]}],"last":true}
                        """, MediaType.APPLICATION_JSON));

        List<RecipeDetailDto> result = client.getAllRecipesWithIngredients();

        assertEquals(List.of("r1", "r2", "r3"), result.stream().map(RecipeDetailDto::id).toList());
        assertEquals("ca chua", result.get(0).ingredients().get(0).normalizedName());
        assertEquals(320.0, result.get(0).nutrition().caloriesPerServing());
        assertEquals(List.of("chay"), result.get(0).tags());
        server.verify();
    }

    @Test
    void singlePageResultDoesNotRequestASecondPage() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        RecipeClient client = new RecipeClient(builder, "http://recipe");

        server.expect(requestTo(URL + 0))
                .andRespond(withSuccess("""
                        {"content":[{"id":"r1","name":"r1","slug":"r1","imageUrl":null,"ingredients":[]}],"last":true}
                        """, MediaType.APPLICATION_JSON));

        assertEquals(1, client.getAllRecipesWithIngredients().size());
        server.verify(); // không có expect nào cho page=1 -> nếu client lỡ gọi thêm sẽ tự fail
    }
}
