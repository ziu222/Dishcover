package com.dishcover.matching.client;

/**
 * Map response của GET /users/me/dietary-preferences (user/dto/DietaryDtos.DietaryPreferenceResponse).
 *
 * @param id id bản ghi hồ sơ ăn uống
 * @param type loại hồ sơ (ALLERGY | DIET | ALLERGY_EXCEPTION | TAG_PREFERENCE...)
 * @param value giá trị người dùng chọn (VD "Hải sản"), được {@code DietProfile} đổi thành ràng buộc
 */
public record DietaryPreferenceDto(Long id, String type, String value) {
}
