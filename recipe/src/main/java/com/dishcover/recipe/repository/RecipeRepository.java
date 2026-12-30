package com.dishcover.recipe.repository;

import com.dishcover.recipe.entity.Recipe;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.time.Instant;

/** Truy cập bảng {@code recipes}, gồm các phép lọc của {@code GET /recipes}. */
public interface RecipeRepository extends JpaRepository<Recipe, String> {

    /** Có tag chứa đoạn chữ này, không phân biệt hoa thường. locate coi %, _ là chữ thường, khác like. */
    String HAS_TAG = "locate(lower(:tag), lower(array_to_string(r.tags, '|'))) > 0";

    @Query("select r from Recipe r where " + HAS_TAG)
    Page<Recipe> findByTag(String tag, Pageable pageable);

    @Query("select r from Recipe r where r.difficulty = :difficulty and " + HAS_TAG)
    Page<Recipe> findByTagAndDifficulty(String tag, String difficulty, Pageable pageable);

    Page<Recipe> findByDifficulty(String difficulty, Pageable pageable);

    /** Tên đã bỏ dấu chứa đoạn chữ đã bỏ dấu: tìm "ca kho" ra "Cá kho tộ". */
    Page<Recipe> findByNormalizedNameContaining(String normalizedNameFragment, Pageable pageable);

    /** Tổng số công thức theo độ khó, dùng cho màn số liệu quản trị. */
    long countByDifficulty(String difficulty);

    /** Số công thức tạo sau mốc chỉ định, dùng cho màn số liệu quản trị. */
    long countByCreatedAtAfter(Instant threshold);
}
