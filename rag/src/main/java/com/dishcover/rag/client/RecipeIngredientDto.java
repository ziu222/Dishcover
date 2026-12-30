package com.dishcover.rag.client;

/**
 * @param name           tên hiển thị, chỉ dùng để đưa vào câu trả lời
 * @param normalizedName khóa tra catalog khi lọc an toàn — tên hiển thị thường không tra được
 */
public record RecipeIngredientDto(String name, String normalizedName) {
}
