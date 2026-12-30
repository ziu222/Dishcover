package com.dishcover.rag.pipeline;

import com.dishcover.common.ingredient.IngredientCatalog;
import com.dishcover.common.ingredient.IngredientEntry;
import com.dishcover.rag.client.DietaryPreferenceDto;
import com.dishcover.rag.client.RagMatchingClient;
import com.dishcover.rag.client.RagRecipeClient;
import com.dishcover.rag.client.RagUserClient;
import com.dishcover.rag.client.RecipeDetailDto;
import com.dishcover.rag.client.RecipeIngredientDto;
import com.dishcover.rag.client.RecipeMatchDto;
import com.dishcover.rag.embedding.EmbeddingGateway;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

class HybridRetrieverTest {

    private final IngredientCatalog catalog = new IngredientCatalog(List.of(
            IngredientEntry.basic("Trứng gà", "trung ga", List.of(), "dam_dong_vat", 21, "trung"),
            IngredientEntry.basic("Tôm", "tom", List.of(), "hai_san", 3, "hai_san"),
            IngredientEntry.basic("Cà chua", "ca chua", List.of(), "rau_cu", 7, null)));

    private final RagMatchingClient matchingClient = Mockito.mock(RagMatchingClient.class);
    private final RagRecipeClient recipeClient = Mockito.mock(RagRecipeClient.class);
    private final RagUserClient userClient = Mockito.mock(RagUserClient.class);
    private final EmbeddingGateway embeddingGateway = Mockito.mock(EmbeddingGateway.class);
    private final HybridRetriever retriever =
            new HybridRetriever(matchingClient, recipeClient, userClient, catalog, embeddingGateway);

    @BeforeEach
    void noNameOrCategoryOrVectorMatchByDefault() {
        when(recipeClient.searchByName(anyString())).thenReturn(List.of());
        when(recipeClient.searchByCategory(anyString())).thenReturn(List.of());
        when(embeddingGateway.embed(anyString())).thenReturn(Optional.empty());
    }

    @Test
    void emptyExtractedIngredientsSkipsMatchingButStillTriesNameChannel() {
        List<RetrievedRecipe> result = retriever.retrieve("Bearer x", "Tiramisu nấu ra sao?", List.of());
        assertTrue(result.isEmpty());
        Mockito.verifyNoInteractions(matchingClient);
    }

    @Test
    void filtersOutCandidateViolatingUserAllergy() {
        when(matchingClient.searchByIngredients(anyString(), any(), anyInt())).thenReturn(List.of(
                new RecipeMatchDto("r1", "Trứng chiên", "trung-chien", 0.8,
                        List.of("trung ga"), List.of(), null, List.of("trung ga"), null),
                new RecipeMatchDto("r2", "Tôm rang me", "tom-rang-me", 0.9,
                        List.of("tom"), List.of(), null, List.of("tom"), null)));
        when(userClient.getDietaryPreferences(anyString())).thenReturn(List.of(
                new DietaryPreferenceDto(1L, "ALLERGY", "hải sản")));

        List<RetrievedRecipe> result = retriever.retrieve("Bearer x", "trứng và tôm", List.of("trung ga", "tom"));

        // r2 chứa "tom" thuộc allergenGroup "hai_san" mà user dị ứng -> bị loại
        assertEquals(1, result.size());
        assertEquals("r1", result.get(0).recipeId());
    }

    @Test
    void noAllergyKeepsAllCandidates() {
        when(matchingClient.searchByIngredients(anyString(), any(), anyInt())).thenReturn(List.of(
                new RecipeMatchDto("r1", "Trứng chiên cà chua", "trung-chien-ca-chua", 0.8,
                        List.of("trung ga", "ca chua"), List.of(), null, List.of("trung ga", "ca chua"), null)));
        when(userClient.getDietaryPreferences(anyString())).thenReturn(List.of());

        List<RetrievedRecipe> result = retriever.retrieve("Bearer x", "trứng và cà chua", List.of("trung ga", "ca chua"));

        assertEquals(1, result.size());
        assertEquals("r1", result.get(0).recipeId());
    }

    @Test
    void nameChannelRecoversExactDishNameQuestionWithNoIngredients() {
        when(recipeClient.searchByName(anyString())).thenReturn(List.of(
                new RecipeDetailDto("r9", "Tiramisu", "tiramisu",
                        List.of(new RecipeIngredientDto("Bánh quy", "banh quy"), new RecipeIngredientDto("Cà phê", "ca phe")), null)));
        when(userClient.getDietaryPreferences(anyString())).thenReturn(List.of());

        List<RetrievedRecipe> result = retriever.retrieve("Bearer x", "Tiramisu nấu ra sao?", List.of());

        assertEquals(1, result.size());
        assertEquals("r9", result.get(0).recipeId());
        assertEquals(List.of("Bánh quy", "Cà phê"), result.get(0).missingIngredients());
        Mockito.verifyNoInteractions(matchingClient);
    }

    /**
     * Live-verify (eval/results/bao-cao-tong-hop-danh-gia.md) cho thấy hỏi THẲNG TÊN món vẫn nên
     * được trả lời kèm cảnh báo thay vì bị chặn hoàn toàn -- người dùng tự quyết định khi đã hỏi
     * đích danh. Chỉ gợi ý CHỦ ĐỘNG (kênh nguyên liệu/danh mục) mới bị chặn cứng như trước.
     */
    @Test
    void nameChannelCandidateKeptWithConflictFlagInsteadOfFiltered() {
        when(recipeClient.searchByName(anyString())).thenReturn(List.of(
                new RecipeDetailDto("r9", "Gỏi tôm", "goi-tom", List.of(new RecipeIngredientDto("Tôm", "tom")), null)));
        when(userClient.getDietaryPreferences(anyString())).thenReturn(List.of(
                new DietaryPreferenceDto(1L, "ALLERGY", "hải sản")));

        List<RetrievedRecipe> result = retriever.retrieve("Bearer x", "Gỏi tôm làm sao?", List.of());

        assertEquals(1, result.size());
        assertEquals("r9", result.get(0).recipeId());
        assertEquals(List.of("Tôm"), result.get(0).dietaryConflicts());
    }

    /** Gợi ý CHỦ ĐỘNG (kênh danh mục) vẫn chặn cứng như trước -- hệ thống không tự đề xuất món vi phạm. */
    @Test
    void categoryChannelCandidateStillFilteredByAllergy() {
        when(recipeClient.searchByCategory(anyString())).thenReturn(List.of(
                new RecipeDetailDto("r9", "Gỏi tôm", "goi-tom", List.of(new RecipeIngredientDto("Tôm", "tom")), null)));
        when(userClient.getDietaryPreferences(anyString())).thenReturn(List.of(
                new DietaryPreferenceDto(1L, "ALLERGY", "hải sản")));

        List<RetrievedRecipe> result = retriever.retrieve("Bearer x", "Gợi ý món dễ làm", List.of());

        assertTrue(result.isEmpty());
    }

    @Test
    void categoryChannelRecoversDifficultyQuestionWithNoIngredients() {
        when(recipeClient.searchByCategory(anyString())).thenReturn(List.of(
                new RecipeDetailDto("r5", "Rau muống xào tỏi", "rau-muong-xao-toi",
                        List.of(new RecipeIngredientDto("Rau muống", "rau muong"), new RecipeIngredientDto("Tỏi", "toi")), null)));
        when(userClient.getDietaryPreferences(anyString())).thenReturn(List.of());

        List<RetrievedRecipe> result = retriever.retrieve("Bearer x", "Gợi ý món dễ làm cho người mới tập nấu ăn.", List.of());

        assertEquals(1, result.size());
        assertEquals("r5", result.get(0).recipeId());
    }

    /**
     * Regression bug thật tìm được lúc live-verify (xem eval/results/bao-cao-tong-hop-danh-gia.md):
     * hỏi thẳng tên món có thật ("Phở bò") vẫn bị từ chối vì kênh nguyên liệu (không liên quan gì
     * tới câu hỏi tên món) đã chiếm đủ TOP_N=5 chỗ trước khi tới lượt kênh tên món trong
     * LinkedHashMap — dù kênh tên món khớp tuyệt đối. Kênh tên món/danh mục PHẢI được ưu tiên giữ
     * chỗ hơn kênh nguyên liệu khi bị cắt bớt bởi TOP_N.
     */
    @Test
    void nameChannelSurvivesTopNCutoffEvenWhenIngredientChannelAloneFillsQuota() {
        List<RecipeMatchDto> fiveUnrelatedIngredientMatches = List.of(
                new RecipeMatchDto("i1", "Món 1", "mon-1", 0.5, List.of(), List.of(), null, List.of(), null),
                new RecipeMatchDto("i2", "Món 2", "mon-2", 0.5, List.of(), List.of(), null, List.of(), null),
                new RecipeMatchDto("i3", "Món 3", "mon-3", 0.5, List.of(), List.of(), null, List.of(), null),
                new RecipeMatchDto("i4", "Món 4", "mon-4", 0.5, List.of(), List.of(), null, List.of(), null),
                new RecipeMatchDto("i5", "Món 5", "mon-5", 0.5, List.of(), List.of(), null, List.of(), null));
        when(matchingClient.searchByIngredients(anyString(), any(), anyInt())).thenReturn(fiveUnrelatedIngredientMatches);
        when(recipeClient.searchByName(anyString())).thenReturn(List.of(
                new RecipeDetailDto("pho_bo", "Phở bò", "pho-bo", List.of(), null)));
        when(userClient.getDietaryPreferences(anyString())).thenReturn(List.of());

        List<RetrievedRecipe> result = retriever.retrieve("Bearer x", "Cho tôi công thức Phở bò được không?",
                List.of("mot nguyen lieu bat ky"));

        assertTrue(result.stream().anyMatch(r -> r.recipeId().equals("pho_bo")),
                "Kênh tên món khớp tuyệt đối phải sống sót qua TOP_N, không bị kênh nguyên liệu lấp đầy chỗ");
    }

    @Test
    void vectorChannelFillsResultWhenOtherChannelsEmpty() {
        when(embeddingGateway.embed(anyString())).thenReturn(Optional.of(new float[]{0.1f, 0.2f}));
        when(matchingClient.vectorSearch(anyString(), any(), anyInt())).thenReturn(List.of(
                new com.dishcover.rag.client.VectorSearchDtos.VectorMatch("r7", 0.9)));
        when(recipeClient.getById("r7")).thenReturn(
                new RecipeDetailDto("r7", "Súp bí đỏ ấm bụng", "sup-bi-do", List.of(new RecipeIngredientDto("Bí đỏ", "bi do")), null));
        when(userClient.getDietaryPreferences(anyString())).thenReturn(List.of());

        List<RetrievedRecipe> result = retriever.retrieve("Bearer x", "món gì ấm bụng mùa đông", List.of());

        assertEquals(1, result.size());
        assertEquals("r7", result.get(0).recipeId());
    }

    @Test
    void vectorChannelDoesNotOverrideHigherPriorityChannelForSameRecipe() {
        when(embeddingGateway.embed(anyString())).thenReturn(Optional.of(new float[]{0.1f, 0.2f}));
        when(matchingClient.vectorSearch(anyString(), any(), anyInt())).thenReturn(List.of(
                new com.dishcover.rag.client.VectorSearchDtos.VectorMatch("r1", 0.9)));
        when(recipeClient.getById("r1")).thenReturn(
                new RecipeDetailDto("r1", "Trứng chiên cà chua", "trung-chien-ca-chua", List.of(), null));
        when(matchingClient.searchByIngredients(anyString(), any(), anyInt())).thenReturn(List.of(
                new RecipeMatchDto("r1", "Trứng chiên cà chua", "trung-chien-ca-chua", 0.8,
                        List.of("trung ga", "ca chua"), List.of(), null, List.of("trung ga", "ca chua"), null)));
        when(userClient.getDietaryPreferences(anyString())).thenReturn(List.of());

        List<RetrievedRecipe> result = retriever.retrieve("Bearer x", "trứng và cà chua", List.of("trung ga", "ca chua"));

        assertEquals(1, result.size());
        assertEquals(List.of("trung ga", "ca chua"), result.get(0).matchedIngredients());
    }

    private void userDeclared(String type, String value) {
        when(userClient.getDietaryPreferences(anyString())).thenReturn(List.of(
                new DietaryPreferenceDto(1L, type, value)));
    }

    private static RecipeMatchDto matchWith(List<String> ingredientNames) {
        return new RecipeMatchDto("r1", "Salad", "salad", 0.8, List.of(), List.of("Phô mai dê"), null,
                ingredientNames, null);
    }

    @Test
    void usesNormalizedNameNotDisplayName() {
        when(recipeClient.searchByCategory(anyString())).thenReturn(List.of(new RecipeDetailDto("r9", "Gỏi", "goi",
                List.of(new RecipeIngredientDto("Tôm sú bóc vỏ", "tom")), null)));
        userDeclared("ALLERGY", "Hải sản");

        assertTrue(retriever.retrieve("Bearer x", "Gợi ý món dễ làm", List.of()).isEmpty());
    }

    @Test
    void unknownIngredientBlockedInProactiveChannels() {
        when(matchingClient.searchByIngredients(anyString(), any(), anyInt()))
                .thenReturn(List.of(matchWith(List.of("goat cheese"))));
        userDeclared("ALLERGY", "Sữa");

        assertTrue(retriever.retrieve("Bearer x", "có rau", List.of("rau")).isEmpty());
    }

    @Test
    void unknownIngredientWarnedWhenAskedByName() {
        when(recipeClient.searchByName(anyString())).thenReturn(List.of(new RecipeDetailDto("r1", "Salad", "salad",
                List.of(new RecipeIngredientDto("Phô mai dê", "goat cheese")), null)));
        userDeclared("ALLERGY", "Sữa");

        List<RetrievedRecipe> result = retriever.retrieve("Bearer x", "Salad làm sao?", List.of());

        assertEquals(1, result.size());
        assertEquals(List.of("nguyên liệu chưa xác định: goat cheese"), result.get(0).dietaryConflicts());
    }

    @Test
    void vegetarianDietBlocksUnflaggedRecipe() {
        when(recipeClient.searchByCategory(anyString())).thenReturn(List.of(
                new RecipeDetailDto("r1", "Canh", "canh", List.of(new RecipeIngredientDto("Cà chua", "ca chua")), null),
                new RecipeDetailDto("r2", "Canh chay", "canh-chay",
                        List.of(new RecipeIngredientDto("Cà chua", "ca chua")), List.of("vegetarian"))));
        userDeclared("DIET", "Chay");

        assertEquals(List.of("r2"), retriever.retrieve("Bearer x", "Gợi ý món dễ làm", List.of())
                .stream().map(RetrievedRecipe::recipeId).toList());
    }

    /** Matching bản cũ chưa trả ingredientNames -> không biết món có gì -> không an toàn. */
    @Test
    void oldMatchingResponseWithoutNamesIsUnsafeForAllergicUser() {
        when(matchingClient.searchByIngredients(anyString(), any(), anyInt())).thenReturn(List.of(matchWith(null)));
        userDeclared("ALLERGY", "Sữa");

        assertTrue(retriever.retrieve("Bearer x", "có rau", List.of("rau")).isEmpty());
    }

    @Test
    void mergedChannelsDedupeSameRecipeId() {
        when(matchingClient.searchByIngredients(anyString(), any(), anyInt())).thenReturn(List.of(
                new RecipeMatchDto("r1", "Trứng chiên cà chua", "trung-chien-ca-chua", 0.8,
                        List.of("trung ga", "ca chua"), List.of(), null, List.of("trung ga", "ca chua"), null)));
        when(recipeClient.searchByName(anyString())).thenReturn(List.of(
                new RecipeDetailDto("r1", "Trứng chiên cà chua", "trung-chien-ca-chua",
                        List.of(new RecipeIngredientDto("Trứng gà", "trung ga")), null)));
        when(userClient.getDietaryPreferences(anyString())).thenReturn(List.of());

        List<RetrievedRecipe> result = retriever.retrieve("Bearer x", "trứng chiên cà chua", List.of("trung ga", "ca chua"));

        // trùng recipeId -> chỉ giữ 1 (ưu tiên bản từ kênh nguyên liệu, có matchedIngredients)
        assertEquals(1, result.size());
        assertEquals(List.of("trung ga", "ca chua"), result.get(0).matchedIngredients());
    }
}
