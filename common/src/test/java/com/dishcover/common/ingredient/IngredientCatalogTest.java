package com.dishcover.common.ingredient;

import com.dishcover.common.text.VietnameseTextNormalizer;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class IngredientCatalogTest {

    private final IngredientCatalog catalog = IngredientCatalog.loadDefault();

    @Test
    void loadsNonEmptyCatalog() {
        assertTrue(catalog.size() >= 150, "catalog phải có ~200 mục, hiện: " + catalog.size());
    }

    @Test
    void resolvesAliasToCanonicalNormalizedName() {
        assertEquals("ca chua", catalog.resolve("Cà chua bi"));
        assertEquals("ca chua", catalog.resolve("tomato"));
        assertEquals("dau hu", catalog.resolve("đậu phụ"));
        assertEquals("trung ga", catalog.resolve("Trứng"));
    }

    @Test
    void unknownIngredientFallsBackToNormalizedInput() {
        assertEquals("thanh long", catalog.resolve("Thanh Long"));
    }

    @Test
    void lookupReturnsFullEntryWithMetadata() {
        IngredientEntry tom = catalog.lookup("tôm sú").orElseThrow();
        assertEquals("tom", tom.normalizedName());
        assertEquals("hai_san", tom.category());
        assertEquals(List.of("hai_san"), tom.allergenGroups());
        assertEquals(2, tom.shelfLifeDays());
    }

    @Test
    void ingredientWithoutAllergenHasEmptyGroups() {
        assertEquals(List.of(), catalog.lookup("ca chua").orElseThrow().allergenGroups());
    }

    @Test
    void everyAllergenGroupIsKnown() {
        Set<String> known = Set.of("hai_san", "ca", "trung", "sua", "dau_phong", "dau_nanh", "me", "gluten", "hat");
        catalog.entries().forEach(e -> assertTrue(known.containsAll(e.allergenGroups()), e.canonicalName()));
    }

    private void assertGroups(Map<String, Set<String>> expected) {
        expected.forEach((name, groups) ->
                assertEquals(groups, Set.copyOf(catalog.lookup(name).orElseThrow().allergenGroups()), name));
    }

    @Test
    void saucesListEveryAllergenGroup() {
        assertGroups(Map.of(
                "dau hao", Set.of("hai_san", "gluten"),
                "nuoc tuong", Set.of("dau_nanh", "gluten"),
                "tuong den", Set.of("dau_nanh", "gluten", "me"),
                "sa te", Set.of("dau_phong")));
    }

    @Test
    void processedFoodsListEveryAllergenGroup() {
        assertGroups(Map.of(
                "mi trung", Set.of("gluten", "trung"),
                "banh quy", Set.of("gluten", "sua", "trung"),
                "pate", Set.of("sua", "gluten", "trung"),
                "xuc xich", Set.of("gluten", "dau_nanh", "sua"),
                "cha ca", Set.of("ca", "gluten"),
                "ca vien", Set.of("ca", "gluten"),
                "tom vien", Set.of("hai_san", "ca", "gluten")));
    }

    @Test
    void fishIsSeparateFromOtherSeafood() {
        assertGroups(Map.of(
                "ca hoi", Set.of("ca"),
                "ca ngu hop", Set.of("ca"),
                "nuoc mam", Set.of("ca"),
                "tom", Set.of("hai_san"),
                "mam tom", Set.of("hai_san")));
    }

    @Test
    void foodsMadeWithFishSauceBelongToFishGroup() {
        assertGroups(Map.of("cha lua", Set.of("ca"), "kim chi", Set.of("ca", "hai_san")));
    }

    @Test
    void dryGoodsDoNotExpireLikeFreshFood() {
        // Đồ khô mà để hạn 1-2 ngày thì tủ lạnh báo "dùng sớm" sai ngay ngày hôm sau.
        for (String name : List.of("khô bò", "mực khô", "men nở", "kỷ tử", "bột chiên xù", "bún gạo khô")) {
            int days = catalog.lookup(name).orElseThrow().shelfLifeDays();
            assertTrue(days >= 60, name + " chỉ để được " + days + " ngày");
        }
    }

    @Test
    void soyMilkIsNotDairy() {
        assertGroups(Map.of("sữa đậu nành", Set.of("dau_nanh")));
    }

    @Test
    void everydayWordsAreNotIngredients() {
        // Bỏ dấu thì "chao" thành "chào"/"cháo", "lươn" thành "luôn": trợ lý sẽ hiểu nhầm câu chat thường.
        for (String word : List.of("chào", "cháo", "luôn")) {
            assertTrue(catalog.lookup(word).isEmpty(), word);
        }
        assertTrue(catalog.lookup("đậu hũ chao").isPresent());
        assertTrue(catalog.lookup("lươn đồng").isPresent());
    }

    @Test
    void lookupUnknownReturnsEmpty() {
        assertTrue(catalog.lookup("nguyên liệu không tồn tại xyz").isEmpty());
    }

    @Test
    void meVsMeChuaDoNotCollide() {
        // "mè" (vừng) và "me chua" (tamarind) phải phân biệt được sau normalize
        assertEquals("me", catalog.resolve("mè"));
        assertEquals("me", catalog.resolve("vừng"));
        assertEquals("me chua", catalog.resolve("me chua"));
    }

    @Test
    void allNormalizedNamesAreUnique() {
        Set<String> seen = new HashSet<>();
        for (IngredientEntry e : catalog.entries()) {
            assertTrue(seen.add(e.normalizedName()),
                    "normalized_name trùng: " + e.normalizedName());
        }
    }

    @Test
    void everyNormalizedNameMatchesNormalizerOutput() {
        // So TRỰC TIẾP với normalizer, không qua resolve() — resolve() luôn trả về normalizedName
        // của chính entry đó (constructor đã index canonicalName) nên không kiểm được JSON viết sai.
        for (IngredientEntry e : catalog.entries()) {
            assertEquals(e.normalizedName(), VietnameseTextNormalizer.normalize(e.canonicalName()),
                    "normalized_name khai báo không khớp normalize(canonicalName) ở '" + e.canonicalName() + "'");
        }
    }

    @Test
    void noAliasCollisionBetweenDifferentIngredients() {
        // Guard cho bug đã xảy ra: "ngô" (bắp) và "ngò" (rau mùi) cùng normalize thành "ngo".
        // Load thành công = không có tranh chấp (constructor ném lỗi nếu có), nhưng kiểm lại tường minh
        // để thông báo lỗi rõ ràng hơn khi ai đó thêm alias mới.
        Map<String, String> owner = new HashMap<>();
        for (IngredientEntry e : catalog.entries()) {
            List<String> keys = new ArrayList<>(List.of(e.canonicalName(), e.normalizedName()));
            if (e.aliases() != null) {
                keys.addAll(e.aliases());
            }
            for (String raw : keys) {
                String key = VietnameseTextNormalizer.normalize(raw);
                if (key.isEmpty()) {
                    continue;
                }
                String prev = owner.putIfAbsent(key, e.normalizedName());
                assertTrue(prev == null || prev.equals(e.normalizedName()),
                        "Khóa '" + key + "' (từ '" + raw + "') bị tranh chấp giữa '"
                                + prev + "' và '" + e.normalizedName() + "'");
            }
        }
    }

    @Test
    void coconutIsReachableByFullName() {
        // "dừa"/"dứa"/"dưa" đều normalize thành "dua" — giới hạn cố hữu của bỏ dấu, không tách được.
        // Chấp nhận: khóa "dua" thuộc về Dứa (cách gõ trần phổ biến nhất);
        // dừa phải tra bằng tên đầy đủ, và các dạng dùng thật của dừa đều có entry riêng.
        assertEquals("cui dua", catalog.resolve("cùi dừa"));
        assertEquals("cui dua", catalog.resolve("dừa nạo"));
        assertEquals("cui dua", catalog.resolve("coconut"));
        assertEquals("nuoc cot dua", catalog.resolve("nước cốt dừa"));
        assertEquals("nuoc dua", catalog.resolve("nước dừa"));
        assertEquals("dua", catalog.resolve("dứa"));
    }

    @Test
    void nutritionIsEitherCompleteOrExplicitlyUnavailable() {
        // Nguyên liệu mới vẫn cần chuẩn hóa/dị ứng khi chưa có nguồn dinh dưỡng.
        // Không bịa số 0 để lấp dữ liệu: hoặc đủ bốn số + trạng thái, hoặc cả nhóm đều null.
        for (IngredientEntry e : catalog.entries()) {
            if (e.caloriesPer100g() == null) {
                assertNull(e.proteinPer100g(), e.normalizedName() + " dữ liệu dinh dưỡng dở dang");
                assertNull(e.carbPer100g(), e.normalizedName() + " dữ liệu dinh dưỡng dở dang");
                assertNull(e.fatPer100g(), e.normalizedName() + " dữ liệu dinh dưỡng dở dang");
                assertNull(e.defaultState(), e.normalizedName() + " chưa có cơ sở trạng thái dinh dưỡng");
                continue;
            }
            assertNotNull(e.caloriesPer100g(), e.normalizedName() + " thiếu caloriesPer100g");
            assertNotNull(e.proteinPer100g(), e.normalizedName() + " thiếu proteinPer100g");
            assertNotNull(e.carbPer100g(), e.normalizedName() + " thiếu carbPer100g");
            assertNotNull(e.fatPer100g(), e.normalizedName() + " thiếu fatPer100g");
            assertTrue(e.caloriesPer100g() >= 0, e.normalizedName() + " calo âm");
            assertTrue(e.proteinPer100g() >= 0 && e.carbPer100g() >= 0 && e.fatPer100g() >= 0,
                    e.normalizedName() + " macro âm");
            assertTrue("RAW".equals(e.defaultState()) || "COOKED".equals(e.defaultState()),
                    e.normalizedName() + " defaultState phải là RAW hoặc COOKED, hiện: " + e.defaultState());
        }
    }

    @Test
    void ngoDoesNotResolveToCorn() {
        // Regression: trước đây resolve("ngò") trả "bap" (Bắp) do collision
        assertEquals("bap", catalog.resolve("ngô"), "'ngô' vẫn phải ra Bắp");
        assertEquals("ngo ri", catalog.resolve("rau mùi"), "'rau mùi' phải ra Ngò rí");
        assertEquals("ngo ri", catalog.resolve("Ngò rí"));
    }
}
