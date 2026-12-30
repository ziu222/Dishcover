package com.dishcover.inventory.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import jakarta.persistence.Version;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

/**
 * Map bảng inventory_service.user_ingredients (schema mặc định cấu hình trong application.yml).
 * Mỗi người dùng có đúng một dòng cho mỗi {@code normalized_name}; ràng buộc khai lại ở đây để H2
 * trong test cũng có, bản thật nằm trong V2__ingredient_levels.sql.
 */
@Entity
@Table(name = "user_ingredients",
        uniqueConstraints = @UniqueConstraint(name = "ux_user_ingredients_name",
                columnNames = {"user_id", "normalized_name"}))
public class UserIngredient {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "ingredient_name", nullable = false)
    private String ingredientName;

    @Column(name = "normalized_name", nullable = false)
    private String normalizedName;

    /** Dữ liệu cũ, chỉ còn đọc cho tới khi Matching thôi dùng. */
    @Column(insertable = false, updatable = false)
    private BigDecimal quantity;

    /** Dữ liệu cũ, chỉ còn đọc cho tới khi Matching thôi dùng. */
    @Column(insertable = false, updatable = false)
    private String unit;

    @Column(name = "expiry_date")
    private LocalDate expiryDate;

    @Column(nullable = false)
    private String source = "MANUAL";

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private Level level = Level.PLENTY;

    @Version
    @Column(nullable = false)
    private Long version;

    @Column(name = "created_at", insertable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at")
    private Instant updatedAt;

    protected UserIngredient() {
    }

    /**
     * @param ingredientName tên thô do người dùng nhập hoặc nhận diện ảnh trả về
     * @param normalizedName tên đã chuẩn hóa qua Ingredient Catalog, khóa so khớp với công thức
     * @param expiryDate     hạn sử dụng, có thể null nếu không xác định
     * @param source         {@code MANUAL} hoặc {@code IMAGE_RECOGNITION}
     */
    public UserIngredient(Long userId, String ingredientName, String normalizedName,
                          LocalDate expiryDate, String source, Level level) {
        this.userId = userId;
        this.ingredientName = ingredientName;
        this.normalizedName = normalizedName;
        this.expiryDate = expiryDate;
        this.source = source;
        this.level = level;
    }

    public Long getId() {
        return id;
    }

    public Long getUserId() {
        return userId;
    }

    public String getIngredientName() {
        return ingredientName;
    }

    public String getNormalizedName() {
        return normalizedName;
    }

    public BigDecimal getQuantity() {
        return quantity;
    }

    public String getUnit() {
        return unit;
    }

    public LocalDate getExpiryDate() {
        return expiryDate;
    }

    public void setExpiryDate(LocalDate expiryDate) {
        this.expiryDate = expiryDate;
        this.updatedAt = Instant.now();
    }

    public String getSource() {
        return source;
    }

    public Level getLevel() {
        return level;
    }

    public void setLevel(Level level) {
        this.level = level;
        this.updatedAt = Instant.now();
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
