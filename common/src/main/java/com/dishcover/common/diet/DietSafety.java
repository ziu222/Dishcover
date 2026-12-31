package com.dishcover.common.diet;

import com.dishcover.common.ingredient.IngredientCatalog;
import com.dishcover.common.ingredient.IngredientEntry;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Quy tắc an toàn dị ứng và ăn chay, dùng chung cho Matching và RAG. Nguyên tắc: không chắc thì coi
 * là không an toàn.
 */
public final class DietSafety {

    /** Nhãn dị ứng của công thức: nhóm tương ứng trong catalog và tên để hiển thị. */
    private enum AllergenFlag {
        SEAFOOD("contains_seafood", Set.of("ca", "hai_san"), "hải sản"),
        DAIRY("contains_dairy", Set.of("sua"), "sữa"),
        EGG("contains_egg", Set.of("trung"), "trứng"),
        GLUTEN("contains_gluten", Set.of("gluten"), "gluten"),
        SESAME("contains_sesame", Set.of("me"), "mè"),
        SOY("contains_soy", Set.of("dau_nanh"), "đậu nành"),
        PEANUT("contains_peanut", Set.of("dau_phong"), "đậu phộng"),
        NUTS("contains_nuts", Set.of("hat", "dau_phong"), "các loại hạt");

        private final String flag;
        private final Set<String> groups;
        private final String label;

        AllergenFlag(String flag, Set<String> groups, String label) {
            this.flag = flag;
            this.groups = groups;
            this.label = label;
        }
    }

    private static final Set<String> FISH_GROUPS = Set.of("ca", "hai_san");
    private static final Set<String> FISH_SAUCES = Set.of("nuoc mam", "dau hao");

    /** Có gốc động vật nhưng không thuộc category "thit" hay nhóm cá/hải sản trong catalog. */
    private static final Set<String> HIDDEN_MEATS = Set.of("nuoc dung ga", "nuoc dung heo", "pate");

    private final IngredientCatalog catalog;

    public DietSafety(IngredientCatalog catalog) {
        this.catalog = catalog;
    }

    /**
     * @param ingredientNames normalizedName mọi nguyên liệu của món; null coi như không có thông tin
     * @param flags           dietaryFlags của công thức; null coi như không có nhãn nào
     * @return lý do món không phù hợp, đủ để hiển thị cho người dùng; rỗng nghĩa là phù hợp
     */
    public List<String> conflicts(DietProfile profile, Collection<String> ingredientNames, Collection<String> flags) {
        Collection<String> names = ingredientNames == null ? List.of() : ingredientNames;
        Collection<String> recipeFlags = flags == null ? List.of() : flags;

        List<IngredientEntry> known = new ArrayList<>();
        List<String> unknown = new ArrayList<>();
        for (String name : names) {
            catalog.lookup(name).ifPresentOrElse(known::add, () -> unknown.add(name));
        }

        Set<String> reasons = new LinkedHashSet<>();
        profile.unrecognized().forEach(v -> reasons.add("mục chưa nhận ra trong hồ sơ: " + v));
        if (!profile.allergenGroups().isEmpty() || !profile.allergyIngredients().isEmpty()) {
            addAllergyConflicts(profile, known, unknown, recipeFlags, reasons);
        }
        if (profile.vegetarian()) {
            addVegetarianConflicts(profile.vegan(), known, recipeFlags, reasons);
        }
        return List.copyOf(reasons);
    }

    private static void addVegetarianConflicts(boolean vegan, List<IngredientEntry> known,
                                               Collection<String> flags, Set<String> reasons) {
        for (IngredientEntry e : known) {
            // Không xét category "hai_san": Rong biển nằm trong đó nhưng là thực vật.
            if ("thit".equals(e.category()) || intersects(e.allergenGroups(), FISH_GROUPS)
                    || HIDDEN_MEATS.contains(e.normalizedName())
                    || vegan && (intersects(e.allergenGroups(), Set.of("trung", "sua"))
                            || "mat ong".equals(e.normalizedName()))) {
                reasons.add(e.canonicalName());
            }
        }
        Set<String> required = vegan ? Set.of("vegan") : Set.of("vegetarian", "vegan");
        Set<String> forbidden = vegan
                ? Set.of("contains_meat", "contains_seafood", "contains_dairy", "contains_egg")
                : Set.of("contains_meat", "contains_seafood");
        if (!intersects(flags, required) || intersects(flags, forbidden)) {
            reasons.add(vegan ? "không có nhãn thuần chay" : "không có nhãn ăn chay");
        }
    }

    private static void addAllergyConflicts(DietProfile profile, List<IngredientEntry> known, List<String> unknown,
                                            Collection<String> flags, Set<String> reasons) {
        unknown.forEach(name -> reasons.add("nguyên liệu chưa xác định: " + name));
        if (known.isEmpty() && unknown.isEmpty()) {
            reasons.add("nguyên liệu chưa xác định");
        }
        for (IngredientEntry e : known) {
            if (profile.allergyIngredients().contains(e.normalizedName())
                    || intersects(allergyGroups(e, profile), profile.allergenGroups())) {
                reasons.add(e.canonicalName());
            }
        }
        for (AllergenFlag f : AllergenFlag.values()) {
            // Món có tôm mang nhãn contains_seafood: tôm đã giải thích nhãn đó, nên không loại oan
            // với người chỉ dị ứng cá.
            boolean explained = known.stream().anyMatch(e -> intersects(e.allergenGroups(), f.groups));
            if (flags.contains(f.flag) && !explained && intersects(f.groups, profile.allergenGroups())) {
                reasons.add("nhãn công thức báo có " + f.label);
            }
        }
    }

    /** Nhóm tính vào dị ứng: bỏ nhóm cá/hải sản của nước mắm, dầu hào nếu người dùng nói dùng được. */
    private static List<String> allergyGroups(IngredientEntry e, DietProfile profile) {
        if (profile.fishSauceAllowed() && FISH_SAUCES.contains(e.normalizedName())) {
            return e.allergenGroups().stream().filter(g -> !FISH_GROUPS.contains(g)).toList();
        }
        return e.allergenGroups();
    }

    private static boolean intersects(Collection<String> a, Collection<String> b) {
        return !Collections.disjoint(a, b);
    }
}
