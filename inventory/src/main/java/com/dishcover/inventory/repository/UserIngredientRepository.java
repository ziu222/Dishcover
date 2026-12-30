package com.dishcover.inventory.repository;

import com.dishcover.inventory.entity.Level;
import com.dishcover.inventory.entity.UserIngredient;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/**
 * Repository Spring Data JPA cho {@link UserIngredient}, thao tác trên bảng
 * {@code inventory_service.user_ingredients}.
 */
public interface UserIngredientRepository extends JpaRepository<UserIngredient, Long> {

    /**
     * Lấy toàn bộ nguyên liệu của một người dùng, không lọc theo trạng thái.
     *
     * @param userId id người dùng
     * @return danh sách nguyên liệu, rỗng nếu người dùng chưa có gì
     */
    List<UserIngredient> findByUserId(Long userId);

    /** Dọn sạch nguyên liệu của 1 user khi tài khoản bị xoá (gọi từ /internal). */
    void deleteByUserId(Long userId);

    /** Bản sao trước khi gộp lô (V2__ingredient_levels.sql) cũng là dữ liệu của người dùng. */
    @Modifying
    @Query(nativeQuery = true, value = "DELETE FROM {h-schema}user_ingredients_legacy WHERE user_id = :userId")
    void deleteLegacyByUserId(Long userId);

    /** Ownership check: chỉ trả về nếu dòng thuộc đúng user — dùng cho GET/PATCH/DELETE 1 item. */
    Optional<UserIngredient> findByIdAndUserId(Long id, Long userId);

    /**
     * Xóa một dòng nguyên liệu, chỉ khi thuộc đúng người dùng sở hữu (ownership check).
     *
     * @param id id dòng nguyên liệu
     * @param userId id người dùng yêu cầu xóa
     * @return số dòng bị xóa (0 nếu id không tồn tại hoặc không thuộc người dùng)
     */
    long deleteByIdAndUserId(Long id, Long userId);

    /**
     * Tạo dòng nếu người dùng chưa có nguyên liệu này. Hai yêu cầu cùng lúc thì database chỉ nhận
     * một, yêu cầu kia không lỗi mà dùng chung dòng đó.
     */
    @Modifying(flushAutomatically = true)
    @Query(nativeQuery = true, value = """
            INSERT INTO {h-schema}user_ingredients
              (user_id, ingredient_name, normalized_name, expiry_date, source, level, version)
            VALUES (:userId, :name, :normalizedName, :expiryDate, :source, 'PLENTY', 0)
            ON CONFLICT DO NOTHING""")
    void insertIfAbsent(Long userId, String name, String normalizedName, LocalDate expiryDate, String source);

    /** Khóa dòng tới hết transaction, để các yêu cầu đồng thời lần lượt cập nhật. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT i FROM UserIngredient i WHERE i.userId = :userId AND i.normalizedName = :normalizedName")
    Optional<UserIngredient> findForUpdate(Long userId, String normalizedName);

    /**
     * Ứng viên cho quét cảnh báo hết hạn hàng ngày ({@code IngredientExpiryScanner}): mọi dòng
     * chưa hết và có hạn dùng trong ngưỡng — NULL ở {@code expiryDate} tự động bị
     * loại vì SQL {@code NULL <= threshold} luôn false, không cần điều kiện IS NOT NULL riêng.
     *
     * @param level     mức cần loại trừ, luôn truyền {@link Level#OUT}
     * @param threshold ngày xa nhất còn tính là "sắp hết hạn" (hôm nay + NEAR_EXPIRY_DAYS)
     */
    List<UserIngredient> findByLevelNotAndExpiryDateLessThanEqual(Level level, LocalDate threshold);
}
