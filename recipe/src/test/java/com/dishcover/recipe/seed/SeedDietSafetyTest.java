package com.dishcover.recipe.seed;

import com.dishcover.common.diet.DietProfile;
import com.dishcover.common.diet.DietProfile.Preference;
import com.dishcover.common.diet.DietSafety;
import com.dishcover.common.ingredient.IngredientCatalog;
import com.dishcover.common.text.VietnameseTextNormalizer;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Chạy {@link DietSafety} trên toàn bộ công thức seed rồi đối chiếu bằng danh sách từ khóa RIÊNG,
 * không dùng catalog, để bắt được cả lỗi dữ liệu của catalog. Test đỏ thì sửa catalog, nhãn công thức
 * hoặc quy tắc; không nới regex.
 */
class SeedDietSafetyTest {

    private static final Map<String, String> ALLERGY_WORDS = Map.of(
            "Cá", "\\b(ca (hoi|ngu|thu|com|loc|basa|vien|kho)|fish|salmon|tuna|anchov\\w*|cod|haddock|mackerel|nuoc mam|worcestershire)\\b",
            "Hải sản", "\\b(tom|muc|cua|ngheu|shrimp|prawns?|crab|squid|clams?|mussels?|oysters?|scallops?|lobster|dau hao|hai san|ca (hoi|ngu|thu|com|loc)|fish|salmon|tuna|anchov\\w*|nuoc mam)\\b",
            "Sữa", "\\b(sua (tuoi|chua|dac)|milk|cheese|butter|cream|yogh?urt|parmesan|mozzarella|feta|cheddar|pho mai|kem|ghee|ricotta)\\b",
            "Trứng", "\\b(trung|eggs?|mayonnaise|mayo)\\b",
            "Đậu phộng", "\\b(dau phong|peanuts?|satay)\\b",
            "Hạt", "\\b(almonds?|cashews?|walnuts?|pecans?|pistachios?|hazelnuts?|hanh nhan|hat dieu|oc cho)\\b",
            "Đậu nành", "\\b(soy|tofu|dau hu|dau nanh|nuoc tuong|tuong den|miso|tempeh|edamame|hoisin)\\b",
            "Mè", "\\b(sesame|tahini|dau me|me rang)\\b",
            "Gluten", "\\b(flour|bread\\w*|pasta|spaghetti|noodles?|wheat|bot mi|banh mi|mi (y|goi|trung)|soy sauce|nuoc tuong|barley|couscous|panko)\\b");
    private static final String MEAT_OR_FISH = "\\b(thit|bo bam|ga (ta|tay)|chicken|beef|pork|bacon|ham|lamb|sausages?|turkey|duck|gelatin|lard|prosciutto|chorizo|fish|salmon|tuna|shrimp|prawns?|tom|nuoc mam|dau hao)\\b";
    private static final String EGG_DAIRY_HONEY = "\\b(trung ga|eggs?|sua (tuoi|chua|dac)|cheese|parmesan|cream|(?<!almond )butter|yogh?urt|mat ong|honey)\\b";

    /** "múc" (động từ) bỏ dấu trùng "mực"; phần còn lại là câu ví dụ món ăn kèm. */
    private static final Pattern HARMLESS_IN_STEPS = Pattern.compile("(?iu)múc|something salty and saucy \\(ie\\. teriyaki chicken\\)");

    private static final IngredientCatalog CATALOG = IngredientCatalog.loadDefault();
    private static final DietSafety SAFETY = new DietSafety(CATALOG);
    private static final List<JsonNode> RECIPES = new ArrayList<>();

    @BeforeAll
    static void loadAllSeedRecipes() throws Exception {
        for (String file : List.of("vn", "au", "themealdb", "spoonacular")) {
            try (InputStream in = SeedDietSafetyTest.class.getResourceAsStream("/seed/recipes-" + file + ".json")) {
                new ObjectMapper().readTree(in).forEach(RECIPES::add);
            }
        }
    }

    static Stream<String> allergies() {
        return ALLERGY_WORDS.keySet().stream();
    }

    @ParameterizedTest
    @MethodSource("allergies")
    void noAllergyViolationInSeedRecipes(String allergy) {
        assertSafeRecipesAvoid(List.of(new Preference("ALLERGY", allergy)), ALLERGY_WORDS.get(allergy));
    }

    @Test
    void noVegetarianViolationInSeedRecipes() {
        assertSafeRecipesAvoid(List.of(new Preference("DIET", "Chay")), MEAT_OR_FISH);
    }

    @Test
    void noVeganViolationInSeedRecipes() {
        assertSafeRecipesAvoid(List.of(new Preference("DIET", "Thuần chay")), MEAT_OR_FISH + "|" + EGG_DAIRY_HONEY);
    }

    @Test
    void combinedProfileStillHasSafeRecipes() {
        assertSafeRecipesAvoid(List.of(new Preference("DIET", "Thuần chay"), new Preference("ALLERGY", "Hải sản")),
                ALLERGY_WORDS.get("Hải sản") + "|" + MEAT_OR_FISH + "|" + EGG_DAIRY_HONEY);
    }

    @Test
    void tagsDoNotContradictDietaryFlags() {
        List<String> wrong = new ArrayList<>();
        for (JsonNode r : RECIPES) {
            List<String> tags = texts(r.path("tags"), null);
            List<String> flags = texts(r.path("dietary_flags"), null);
            for (String kind : List.of("dairy", "gluten")) {
                if (tags.contains(kind + " free") && flags.contains("contains_" + kind)) {
                    wrong.add(r.path("name").asText() + ": " + kind + " free");
                }
            }
        }
        assertEquals(List.of(), wrong);
    }

    private static void assertSafeRecipesAvoid(List<Preference> prefs, String forbiddenWords) {
        Pattern forbidden = Pattern.compile(forbiddenWords);
        DietProfile profile = DietProfile.of(prefs, CATALOG);
        List<JsonNode> safe = RECIPES.stream()
                .filter(r -> SAFETY.conflicts(profile, texts(r.path("ingredients"), "normalized_name"),
                        texts(r.path("dietary_flags"), null)).isEmpty())
                .toList();

        assertFalse(safe.isEmpty(), "không còn món nào cho " + prefs);
        List<String> violations = new ArrayList<>();
        for (JsonNode r : safe) {
            List<String> texts = texts(r.path("ingredients"), "name");
            // Các bước nấu cũng có thể nhắc thứ không kê ở nguyên liệu (VD "áo qua bột mì")
            texts(r.path("steps"), "content").forEach(s -> texts.add(HARMLESS_IN_STEPS.matcher(s).replaceAll("")));
            for (String name : texts) {
                if (forbidden.matcher(VietnameseTextNormalizer.normalize(name)).find()) {
                    violations.add(r.path("name").asText() + ": " + name);
                }
            }
        }
        assertEquals(List.of(), violations);
    }

    private static List<String> texts(JsonNode array, String field) {
        List<String> out = new ArrayList<>();
        array.forEach(n -> out.add(field == null ? n.asText() : n.path(field).asText()));
        return out;
    }
}
