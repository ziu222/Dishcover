package com.dishcover.recipe.entity;

/**
 * Nguyên liệu nằm trong {@link Recipe}, không lưu riêng.
 *
 * @param ingredientId   mã tự sinh từ tên chuẩn hóa
 * @param name           tên hiển thị
 * @param normalizedName tên bỏ dấu, lowercase, dùng để so khớp với tủ lạnh
 * @param amount         số lượng, null khi công thức không ghi
 * @param essential      true nếu là nguyên liệu chính
 * @param weight         trọng số chấm điểm (chính 1.0, phụ 0.3)
 */
public record RecipeIngredient(
        String ingredientId,
        String name,
        String normalizedName,
        Double amount,
        String unit,
        boolean essential,
        double weight
) {
}
