package com.dishcover.common.diet;

import com.dishcover.common.diet.DietProfile.Preference;
import com.dishcover.common.ingredient.IngredientCatalog;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class DietProfileTest {

    private final IngredientCatalog catalog = IngredientCatalog.loadDefault();

    private DietProfile profile(String type, String value) {
        return DietProfile.of(List.of(new Preference(type, value)), catalog);
    }

    @Test
    void seafoodAllergyIncludesFish() {
        for (String value : List.of("Hải sản", "HẢI SẢN ", "hai san")) {
            assertEquals(Set.of("hai_san", "ca"), profile("ALLERGY", value).allergenGroups(), value);
        }
        assertEquals(Set.of("ca"), profile("ALLERGY", "Cá").allergenGroups());
    }

    @Test
    void everyAllergyGroupIsRecognized() {
        for (String value : List.of("Trứng", "Sữa", "Đậu phộng", "Đậu nành", "Mè", "Gluten", "Hạt")) {
            assertEquals(1, profile("ALLERGY", value).allergenGroups().size(), value);
        }
    }

    @Test
    void ingredientAllergyUsesItsGroupsOrItself() {
        assertEquals(Set.of("hai_san", "ca"), profile("ALLERGY", "Tôm").allergenGroups());
        assertEquals(Set.of("thit bo"), profile("ALLERGY", "Thịt bò").allergyIngredients());
    }

    @Test
    void unknownAllergyIsReportedNotIgnored() {
        assertEquals(List.of("tôm càng xanh"), profile("ALLERGY", "tôm càng xanh").unrecognized());
        assertFalse(DietProfile.isRecognized("ALLERGY", "tôm càng xanh", catalog));
        assertFalse(DietProfile.isRecognized("ALLERGY", " ", catalog));
        assertTrue(DietProfile.isRecognized("ALLERGY", "hai san", catalog));
    }

    @Test
    void vegetarianAndVeganDiets() {
        for (String value : List.of("Chay", "Ăn chay")) {
            assertTrue(profile("DIET", value).vegetarian(), value);
            assertFalse(profile("DIET", value).vegan(), value);
        }
        assertTrue(profile("DIET", "Thuần chay").vegetarian());
        assertTrue(profile("DIET", "Thuần chay").vegan());
    }

    @Test
    void unknownDietIsReportedNotIgnored() {
        assertEquals(List.of("keto"), profile("DIET", "keto").unrecognized());
        assertFalse(DietProfile.isRecognized("DIET", "keto", catalog));
    }

    @Test
    void fishSauceExceptionIsOffUnlessDeclared() {
        assertFalse(profile("ALLERGY", "Cá").fishSauceAllowed());
        assertTrue(profile("ALLERGY_EXCEPTION", "nước mắm, dầu hào").fishSauceAllowed());
        assertFalse(DietProfile.isRecognized("ALLERGY_EXCEPTION", "tôm", catalog));
        assertFalse(profile("ALLERGY_EXCEPTION", "tôm").fishSauceAllowed());
    }

    @Test
    void otherPreferenceTypesAreIgnored() {
        assertTrue(DietProfile.isRecognized("HOUSEHOLD_SIZE", "2 người", catalog));
        assertEquals(new DietProfile(Set.of(), Set.of(), false, false, false, List.of()),
                profile("TAG_PREFERENCE", "high protein"));
    }
}
