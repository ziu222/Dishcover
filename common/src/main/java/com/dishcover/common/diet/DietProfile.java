package com.dishcover.common.diet;

import com.dishcover.common.ingredient.IngredientCatalog;
import com.dishcover.common.ingredient.IngredientEntry;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static com.dishcover.common.text.VietnameseTextNormalizer.normalize;

/**
 * Hồ sơ ăn uống của người dùng, đã đổi từ các mục đã khai sang ràng buộc máy hiểu được. Dùng chung
 * cho Matching và RAG để hai nơi không lọc lệch nhau.
 *
 * @param allergenGroups     nhóm dị ứng đã khai (VD "hai_san")
 * @param allergyIngredients nguyên liệu dị ứng không thuộc nhóm nào (normalizedName, VD "ca chua")
 * @param vegetarian         ăn chay; luôn true khi {@code vegan} true
 * @param vegan              thuần chay
 * @param fishSauceAllowed   dị ứng cá/hải sản nhưng dùng được nước mắm, dầu hào
 * @param unrecognized       mục dị ứng/chế độ ăn không hiểu được, giữ nguyên văn để báo lại người
 *                           dùng. Khác rỗng nghĩa là CHƯA lọc đủ, không được coi món nào là an toàn
 */
public record DietProfile(Set<String> allergenGroups, Set<String> allergyIngredients,
                          boolean vegetarian, boolean vegan, boolean fishSauceAllowed,
                          List<String> unrecognized) {

    private static final Map<String, Set<String>> ALLERGY_GROUPS = Map.of(
            "hai san", Set.of("hai_san", "ca"),
            "ca", Set.of("ca"),
            "trung", Set.of("trung"),
            "sua", Set.of("sua"),
            "dau phong", Set.of("dau_phong"),
            "dau nanh", Set.of("dau_nanh"),
            "me", Set.of("me"),
            "gluten", Set.of("gluten"),
            "hat", Set.of("hat"));
    private static final Set<String> VEGETARIAN_VALUES = Set.of("chay", "an chay");
    private static final String VEGAN_VALUE = "thuan chay";
    private static final String FISH_SAUCE_VALUE = "nuoc mam dau hao";

    /** Một mục người dùng đã khai, đúng cặp type/value mà User Service lưu. */
    public record Preference(String type, String value) {
    }

    /**
     * @param preferences mọi mục trong hồ sơ; loại không liên quan đến an toàn được bỏ qua
     * @param catalog     từ điển nguyên liệu, để hiểu dị ứng khai theo tên nguyên liệu (VD "Tôm")
     */
    public static DietProfile of(Collection<Preference> preferences, IngredientCatalog catalog) {
        Set<String> groups = new HashSet<>();
        Set<String> ingredients = new HashSet<>();
        List<String> unrecognized = new ArrayList<>();
        boolean vegetarian = false;
        boolean vegan = false;
        boolean fishSauceAllowed = false;

        for (Preference p : preferences) {
            if (!isRecognized(p.type(), p.value(), catalog)) {
                unrecognized.add(p.value());
                continue;
            }
            String value = normalize(p.value());
            if ("ALLERGY".equals(p.type())) {
                addAllergy(p.value(), catalog, groups, ingredients);
            } else if ("DIET".equals(p.type())) {
                vegetarian = true;
                vegan |= VEGAN_VALUE.equals(value);
            } else if ("ALLERGY_EXCEPTION".equals(p.type())) {
                fishSauceAllowed = true;
            }
        }
        return new DietProfile(Set.copyOf(groups), Set.copyOf(ingredients), vegetarian, vegan,
                fishSauceAllowed, List.copyOf(unrecognized));
    }

    /** @return false nếu là dị ứng/chế độ ăn hệ thống không lọc được; true với mọi loại khác */
    public static boolean isRecognized(String type, String value, IngredientCatalog catalog) {
        String v = normalize(value);
        return switch (type) {
            case "ALLERGY" -> ALLERGY_GROUPS.containsKey(v) || allergyIngredient(value, catalog).isPresent();
            case "DIET" -> VEGETARIAN_VALUES.contains(v) || VEGAN_VALUE.equals(v);
            case "ALLERGY_EXCEPTION" -> FISH_SAUCE_VALUE.equals(v);
            default -> true;
        };
    }

    /**
     * Dị ứng khai theo tên nguyên liệu phải khớp cả dấu: {@code lookup} bỏ dấu nên "bò" ra Bơ, "dừa" ra
     * Dứa. Thịt chưa được nhận vì catalog chưa có nhóm gà/bò/heo, khớp một tên sẽ sót các phần khác.
     */
    private static Optional<IngredientEntry> allergyIngredient(String value, IngredientCatalog catalog) {
        String typed = lowerNfc(value);
        return catalog.lookup(value)
                .filter(e -> !"thit".equals(e.category()))
                .filter(e -> lowerNfc(e.canonicalName()).equals(typed)
                        || e.aliases().stream().anyMatch(a -> lowerNfc(a).equals(typed)));
    }

    private static String lowerNfc(String s) {
        return s == null ? "" : Normalizer.normalize(s.trim().toLowerCase(Locale.ROOT), Normalizer.Form.NFC);
    }

    private static void addAllergy(String value, IngredientCatalog catalog,
                                   Set<String> groups, Set<String> ingredients) {
        Set<String> group = ALLERGY_GROUPS.get(normalize(value));
        if (group != null) {
            groups.addAll(group);
            return;
        }
        allergyIngredient(value, catalog).ifPresent(e -> {
            if (e.allergenGroups().isEmpty()) {
                ingredients.add(e.normalizedName());
            }
            groups.addAll(e.allergenGroups());
            if (e.allergenGroups().contains("hai_san")) {
                groups.add("ca");
            }
        });
    }
}
