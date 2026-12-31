package com.dishcover.common.diet;

import com.dishcover.common.diet.DietProfile.Preference;
import com.dishcover.common.ingredient.IngredientCatalog;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class DietSafetyTest {

    private final IngredientCatalog catalog = IngredientCatalog.loadDefault();
    private final DietSafety safety = new DietSafety(catalog);

    private List<String> conflicts(List<Preference> prefs, List<String> ingredients, List<String> flags) {
        return safety.conflicts(DietProfile.of(prefs, catalog), ingredients, flags);
    }

    private static Preference pref(String type, String value) {
        return new Preference(type, value);
    }

    private static List<Preference> allergy(String value) {
        return List.of(pref("ALLERGY", value));
    }

    @Test
    void allergyBlocksEveryIngredientOfItsGroups() {
        assertEquals(List.of("Tôm"), conflicts(allergy("hải sản"), List.of("tom"), List.of()));
        assertEquals(List.of("Cá hồi"), conflicts(allergy("HẢI SẢN "), List.of("ca hoi"), List.of()));
        assertEquals(List.of("Cá hồi"), conflicts(allergy("Cá"), List.of("ca hoi"), List.of()));
        assertEquals(List.of("Tôm khô"), conflicts(allergy("Tôm"), List.of("tom kho"), List.of()));
        assertEquals(List.of("Cà chua"), conflicts(allergy("Cà chua"), List.of("ca chua"), List.of()));
        assertEquals(List.of("Mì trứng"), conflicts(allergy("Trứng"), List.of("mi trung"), List.of()));
        assertEquals(List.of(), conflicts(allergy("Cá"), List.of("tom", "ca chua"), List.of()));
    }

    @Test
    void unknownIngredientIsUnsafeOnlyForAllergicUser() {
        assertEquals(List.of("nguyên liệu chưa xác định: goat cheese"),
                conflicts(allergy("Sữa"), List.of("goat cheese"), List.of()));
        assertEquals(List.of("nguyên liệu chưa xác định: goat cheese"),
                conflicts(allergy("Cà chua"), List.of("goat cheese"), List.of()));
        assertEquals(List.of(), conflicts(List.of(), List.of("goat cheese"), null));
    }

    @Test
    void missingIngredientListIsUnsafeForAllergicUser() {
        assertEquals(List.of("nguyên liệu chưa xác định"), conflicts(allergy("Sữa"), null, null));
        assertEquals(List.of("nguyên liệu chưa xác định"), conflicts(allergy("Sữa"), List.of(), List.of()));
        assertEquals(List.of(), conflicts(List.of(), null, null));
    }

    @Test
    void unrecognizedProfileEntryMakesEveryRecipeUnsafe() {
        assertEquals(List.of("mục chưa nhận ra trong hồ sơ: tôm càng xanh"),
                conflicts(allergy("tôm càng xanh"), List.of("ca chua"), List.of()));
    }

    @Test
    void fishSauceExceptionCoversOnlyFishSauceAndOysterSauce() {
        List<Preference> seafoodButSauceOk = List.of(
                pref("ALLERGY", "Hải sản"), pref("ALLERGY_EXCEPTION", "nước mắm, dầu hào"));
        assertEquals(List.of("Nước mắm"), conflicts(allergy("Hải sản"), List.of("nuoc mam"), List.of()));
        assertEquals(List.of(), conflicts(seafoodButSauceOk, List.of("nuoc mam"), List.of("contains_seafood")));
        assertEquals(List.of("Mắm tôm"), conflicts(seafoodButSauceOk, List.of("mam tom"), List.of()));
    }

    @Test
    void fishSauceExceptionDoesNotLiftGlutenAllergy() {
        assertEquals(List.of("Dầu hào"), conflicts(
                List.of(pref("ALLERGY", "Gluten"), pref("ALLERGY_EXCEPTION", "nước mắm, dầu hào")),
                List.of("dau hao"), List.of()));
    }

    @Test
    void vegetarianNeedsFlagAndNoAnimalIngredient() {
        for (String diet : List.of("Chay", "Ăn chay")) {
            List<Preference> prefs = List.of(pref("DIET", diet));
            assertEquals(List.of(), conflicts(prefs, List.of("trung ga"), List.of("vegetarian")));
            assertEquals(List.of(), conflicts(prefs, List.of("rong bien"), List.of("vegan")));
            assertEquals(List.of("không có nhãn ăn chay"), conflicts(prefs, List.of("ca chua"), null));
            assertEquals(List.of("không có nhãn ăn chay"),
                    conflicts(prefs, List.of("ca chua"), List.of("vegetarian", "contains_meat")));
            for (String animal : List.of("thit bo", "tom", "nuoc mam", "nuoc dung ga", "nuoc dung heo", "pate")) {
                assertEquals(1, conflicts(prefs, List.of(animal), List.of("vegetarian")).size(), animal);
            }
        }
        assertEquals(List.of("Nước dùng gà"),
                conflicts(List.of(pref("DIET", "Chay")), List.of("nuoc dung ga"), List.of("vegetarian")));
    }

    @Test
    void fishSauceExceptionDoesNotApplyToVegetarians() {
        assertEquals(List.of("Nước mắm"), conflicts(
                List.of(pref("DIET", "Chay"), pref("ALLERGY_EXCEPTION", "nước mắm, dầu hào")),
                List.of("nuoc mam"), List.of("vegetarian")));
    }

    @Test
    void veganAlsoExcludesEggDairyAndHoney() {
        List<Preference> vegan = List.of(pref("DIET", "Thuần chay"));
        assertEquals(List.of(), conflicts(vegan, List.of("ca chua"), List.of("vegan")));
        assertEquals(List.of("Mật ong"), conflicts(vegan, List.of("mat ong"), List.of("vegan")));
        assertEquals(List.of("Trứng gà"), conflicts(vegan, List.of("trung ga"), List.of("vegan")));
        assertEquals(List.of("Sữa tươi"), conflicts(vegan, List.of("sua tuoi"), List.of("vegan")));
        assertEquals(List.of("không có nhãn thuần chay"),
                conflicts(vegan, List.of("ca chua"), List.of("vegan", "contains_dairy")));
        assertEquals(List.of("không có nhãn thuần chay"),
                conflicts(vegan, List.of("ca chua"), List.of("vegetarian")));
    }

    @Test
    void dietAndAllergyApplyTogether() {
        assertEquals(List.of("Đậu hũ"), conflicts(
                List.of(pref("DIET", "Thuần chay"), pref("ALLERGY", "Đậu nành")), List.of("dau hu"), List.of("vegan")));
    }

    @Test
    void recipeFlagCountsOnlyWhenNoIngredientExplainsIt() {
        assertEquals(List.of("nhãn công thức báo có sữa"),
                conflicts(allergy("Sữa"), List.of("ca chua"), List.of("contains_dairy")));
        assertEquals(List.of(), conflicts(allergy("Cá"), List.of("tom"), List.of("contains_seafood")));
        assertEquals(List.of("nhãn công thức báo có đậu nành"),
                conflicts(allergy("Đậu nành"), List.of("ca chua"), List.of("contains_soy")));
        assertEquals(List.of("nhãn công thức báo có đậu phộng"),
                conflicts(allergy("Đậu phộng"), List.of("ca chua"), List.of("contains_peanut")));
    }
}
