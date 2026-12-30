package com.dishcover.recipe.entity;

import com.dishcover.common.nutrition.RecipeNutrition;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.List;

/** Bảng recipes. id là chuỗi có ý nghĩa (VD "vn_ca_kho_to"), không tự sinh. */
@Entity
@Table(name = "recipes")
public class Recipe {

    @Id
    private String id;

    private String name;

    /** name đã chuẩn hóa (bỏ dấu, lowercase) — để tìm kiếm không phân biệt dấu, giống normalized_name của nguyên liệu. */
    private String normalizedName;

    private String slug;

    private int cookTimeMinutes;

    private String difficulty; // EASY | MEDIUM | HARD

    /** Null khi chưa phân loại: vẫn tìm được nhưng không được ghép vào bữa. */
    @Enumerated(EnumType.STRING)
    private DishType dishType;

    private List<String> tags;

    private List<String> dietaryFlags;

    /** Lưu JSONB. Phần tử phải có equals (record), không thì Hibernate tưởng mỗi lần đọc là một lần sửa. */
    @JdbcTypeCode(SqlTypes.JSON)
    private List<RecipeIngredient> ingredients;

    @JdbcTypeCode(SqlTypes.JSON)
    private List<RecipeStep> steps;

    /** Số khẩu phần — mẫu số chia calo/macro tổng thành calo/macro mỗi khẩu phần. Null khi không rõ. */
    private Integer servings;

    /** Calo/macro mỗi khẩu phần (null khi thiếu servings), tính tại thời điểm ghi (create/update) qua RecipeNutritionCalculator. */
    @JdbcTypeCode(SqlTypes.JSON)
    private RecipeNutrition nutrition;

    private String imageUrl;

    private String videoUrl;

    private Instant createdAt;

    @UpdateTimestamp
    private Instant updatedAt;

    /** Null khi chưa lưu, nhờ vậy Spring Data biết là dòng mới dù id tự đặt. */
    @Version
    private Long version;

    /** Constructor rỗng bắt buộc cho JPA. */
    protected Recipe() {
    }

    /**
     * Khởi tạo một công thức mới.
     *
     * @param id               id có ý nghĩa (VD "vn_ca_kho_to"), không tự sinh ngẫu nhiên
     * @param name             tên công thức
     * @param slug             slug dùng cho URL thân thiện
     * @param cookTimeMinutes  thời gian nấu ước tính, tính bằng phút
     * @param difficulty       độ khó (EASY | MEDIUM | HARD)
     * @param tags             danh sách tag phân loại, null thành danh sách rỗng
     * @param dietaryFlags     danh sách cờ chế độ ăn (VD contains_egg), null thành danh sách rỗng
     * @param ingredients      danh sách nguyên liệu của công thức
     * @param steps            danh sách bước nấu của công thức
     * @param servings         số khẩu phần
     * @param nutrition        calo/macro mỗi khẩu phần, tính sẵn từ ingredients+servings
     * @param imageUrl         URL ảnh minh họa (Cloudinary)
     * @param videoUrl         URL video hướng dẫn, có thể null
     * @param createdAt        thời điểm tạo
     */
    public Recipe(String id, String name, String slug, int cookTimeMinutes, String difficulty,
                  List<String> tags, List<String> dietaryFlags, List<RecipeIngredient> ingredients,
                  List<RecipeStep> steps, Integer servings, RecipeNutrition nutrition,
                  String imageUrl, String videoUrl, Instant createdAt) {
        this.id = id;
        this.name = name;
        this.slug = slug;
        this.cookTimeMinutes = cookTimeMinutes;
        this.difficulty = difficulty;
        this.tags = tags == null ? List.of() : tags;
        this.dietaryFlags = dietaryFlags == null ? List.of() : dietaryFlags;
        this.ingredients = ingredients;
        this.steps = steps;
        this.servings = servings;
        this.nutrition = nutrition;
        this.imageUrl = imageUrl;
        this.videoUrl = videoUrl;
        this.createdAt = createdAt;
    }

    /** @return id của công thức */
    public String getId() {
        return id;
    }

    /** @return tên công thức */
    public String getName() {
        return name;
    }

    /** @param name tên công thức mới */
    public void setName(String name) {
        this.name = name;
    }

    /** @return tên công thức đã chuẩn hóa (bỏ dấu, lowercase) */
    public String getNormalizedName() {
        return normalizedName;
    }

    /** @param normalizedName tên công thức đã chuẩn hóa mới */
    public void setNormalizedName(String normalizedName) {
        this.normalizedName = normalizedName;
    }

    /** @return slug dùng cho URL thân thiện */
    public String getSlug() {
        return slug;
    }

    /** @return thời gian nấu ước tính, tính bằng phút */
    public int getCookTimeMinutes() {
        return cookTimeMinutes;
    }

    /** @param cookTimeMinutes thời gian nấu ước tính mới, tính bằng phút */
    public void setCookTimeMinutes(int cookTimeMinutes) {
        this.cookTimeMinutes = cookTimeMinutes;
    }

    /** @return độ khó của công thức (EASY | MEDIUM | HARD) */
    public String getDifficulty() {
        return difficulty;
    }

    /** @param difficulty độ khó mới (EASY | MEDIUM | HARD) */
    public void setDifficulty(String difficulty) {
        this.difficulty = difficulty;
    }

    /** @return loại món, null khi chưa phân loại */
    public DishType getDishType() {
        return dishType;
    }

    /** @param dishType loại món mới */
    public void setDishType(DishType dishType) {
        this.dishType = dishType;
    }

    /** @return danh sách tag phân loại */
    public List<String> getTags() {
        return tags;
    }

    /** @param tags danh sách tag phân loại mới */
    public void setTags(List<String> tags) {
        this.tags = tags;
    }

    /** @return danh sách cờ chế độ ăn */
    public List<String> getDietaryFlags() {
        return dietaryFlags;
    }

    /** @param dietaryFlags danh sách cờ chế độ ăn mới */
    public void setDietaryFlags(List<String> dietaryFlags) {
        this.dietaryFlags = dietaryFlags;
    }

    /** @return danh sách nguyên liệu của công thức */
    public List<RecipeIngredient> getIngredients() {
        return ingredients;
    }

    /** @param ingredients danh sách nguyên liệu mới */
    public void setIngredients(List<RecipeIngredient> ingredients) {
        this.ingredients = ingredients;
    }

    /** @return danh sách bước nấu của công thức */
    public List<RecipeStep> getSteps() {
        return steps;
    }

    /** @param steps danh sách bước nấu mới */
    public void setSteps(List<RecipeStep> steps) {
        this.steps = steps;
    }

    /** @return số khẩu phần */
    public Integer getServings() {
        return servings;
    }

    /** @param servings số khẩu phần mới */
    public void setServings(Integer servings) {
        this.servings = servings;
    }

    /** @return calo/macro mỗi khẩu phần */
    public RecipeNutrition getNutrition() {
        return nutrition;
    }

    /** @param nutrition calo/macro mỗi khẩu phần mới, tính lại từ ingredients+servings */
    public void setNutrition(RecipeNutrition nutrition) {
        this.nutrition = nutrition;
    }

    /** @return URL ảnh minh họa */
    public String getImageUrl() {
        return imageUrl;
    }

    /** @param imageUrl URL ảnh minh họa mới */
    public void setImageUrl(String imageUrl) {
        this.imageUrl = imageUrl;
    }

    /** @return URL video hướng dẫn, có thể null */
    public String getVideoUrl() {
        return videoUrl;
    }

    /** @param videoUrl URL video hướng dẫn mới */
    public void setVideoUrl(String videoUrl) {
        this.videoUrl = videoUrl;
    }

    /** @return thời điểm tạo công thức */
    public Instant getCreatedAt() {
        return createdAt;
    }

    /** @return thời điểm nội dung đổi lần cuối */
    public Instant getUpdatedAt() {
        return updatedAt;
    }

    /** @return số phiên bản, tăng 1 mỗi lần nội dung đổi */
    public Long getVersion() {
        return version;
    }
}
