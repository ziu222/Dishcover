package com.dishcover.inventory.dto;

import com.dishcover.inventory.entity.Level;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** Gom nhóm toàn bộ DTO request/response của Inventory Service (class chỉ chứa các record tĩnh, không khởi tạo được). */
public final class InventoryDtos {

    /** Tên phải còn chữ hoặc số sau khi chuẩn hóa; "???" sẽ ra chuỗi rỗng và gộp nhầm với tên khác. */
    static final String NAME_PATTERN = "(?s).*[\\p{IsLatin}0-9].*";

    private InventoryDtos() {
    }

    /**
     * ingredientName là tên thô (người dùng gõ hoặc Vision trả về) — server tự chuẩn hóa, không tin client gửi normalizedName.
     *
     * @param ingredientName tên nguyên liệu thô do client gửi lên
     * @param expiryDate hạn sử dụng; nếu để trống, service tự suy ra từ bảng hạn dùng mặc định
     */
    public record AddItemRequest(
            // @Size khớp độ dài cột DB (VARCHAR 100) — chặn tại biên trả 422 thay vì để giá trị
            // quá cỡ lọt xuống DB gây DataIntegrityViolation (từng bị che thành 401).
            @NotBlank @Size(max = 100)
            @Pattern(regexp = NAME_PATTERN, message = "Tên nguyên liệu không hợp lệ") String ingredientName,
            LocalDate expiryDate
    ) {
    }

    /**
     * Request cập nhật một phần (partial update) một dòng nguyên liệu đã tồn tại — mọi field
     * đều tùy chọn, field null nghĩa là giữ nguyên giá trị cũ, chỉ field khác null mới được ghi.
     *
     * @param level mức mới; {@code OUT} nghĩa là đã hết
     */
    public record UpdateItemRequest(Level level, LocalDate expiryDate) {
    }

    /**
     * Request thêm nhiều nguyên liệu cùng lúc (dùng sau bước xác nhận nhận diện ảnh).
     *
     * @param items danh sách nguyên liệu cần thêm, không được rỗng
     */
    public record BatchAddRequest(
            @NotEmpty @Valid List<AddItemRequest> items
    ) {
    }

    /**
     * Đổi mức một nguyên liệu, tìm theo tên vì người dùng có thể báo cả thứ chưa có trong tủ.
     *
     * @param expiryDate hạn dùng mới, null thì giữ hạn cũ (đồ vừa mua lại thì lấy hạn mặc định)
     */
    public record LevelChange(
            @NotBlank @Size(max = 100)
            @Pattern(regexp = NAME_PATTERN, message = "Tên nguyên liệu không hợp lệ") String ingredientName,
            @NotNull Level level,
            LocalDate expiryDate
    ) {
    }

    /** Đổi mức nhiều nguyên liệu trong một lần, ví dụ sau khi nấu xong. */
    public record LevelChangesRequest(
            @NotEmpty @Size(max = 100) @Valid List<LevelChange> items
    ) {
    }

    /**
     * DTO trả về cho client cho một dòng nguyên liệu trong tủ lạnh ảo. {@code status} ở đây là
     * giá trị đã được tính lại (derived) theo hạn dùng tại thời điểm trả response, không phải
     * đọc thẳng từ cột lưu trữ trong DB.
     *
     * @param normalizedName tên đã chuẩn hóa dùng làm khóa so khớp nội bộ
     * @param source nguồn nhập liệu ({@code MANUAL} hoặc {@code IMAGE_RECOGNITION})
     * @param status trạng thái hiển thị đã được derive (FRESH/EXPIRING_SOON/EXPIRED, mức OUT thành USED)
     * @param quantity số lượng cũ, null với dòng mới; sẽ bỏ khi Matching thôi dùng
     */
    public record InventoryItemResponse(
            Long id,
            String ingredientName,
            String normalizedName,
            BigDecimal quantity,
            String unit,
            LocalDate expiryDate,
            String source,
            String status,
            Level level
    ) {
    }
}
