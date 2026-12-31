package com.dishcover.recipe.entity;

/**
 * Trang đã đọc khi biên soạn công thức, không lấy ảnh hay dinh dưỡng của trang đó.
 *
 * @param accessedAt ngày đọc, dạng yyyy-MM-dd
 */
public record RecipeSource(String title, String url, String accessedAt) {
}
