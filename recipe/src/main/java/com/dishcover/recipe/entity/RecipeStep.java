package com.dishcover.recipe.entity;

import org.springframework.data.mongodb.core.mapping.Field;

/**
 * Bước nấu nằm trong {@link Recipe}, không lưu riêng.
 *
 * @param order           thứ tự, bắt đầu từ 1
 * @param durationMinutes thời gian ước tính, tính bằng phút
 */
public record RecipeStep(
        int order,
        String title,
        String content,
        @Field("duration_minutes") int durationMinutes
) {
}
