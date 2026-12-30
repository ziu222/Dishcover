package com.dishcover.inventory.service;

import com.dishcover.common.ingredient.DefaultShelfLifeTable;
import com.dishcover.common.ingredient.IngredientCatalog;
import com.dishcover.common.ingredient.IngredientEntry;
import com.dishcover.inventory.dto.InventoryDtos.AddItemRequest;
import com.dishcover.inventory.dto.InventoryDtos.InventoryItemResponse;
import com.dishcover.inventory.dto.InventoryDtos.LevelChange;
import com.dishcover.inventory.dto.InventoryDtos.UpdateItemRequest;
import com.dishcover.inventory.entity.Level;
import com.dishcover.inventory.entity.UserIngredient;
import com.dishcover.common.exception.ResourceNotFoundException;
import com.dishcover.inventory.repository.UserIngredientRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * Mỗi người dùng có đúng một dòng cho mỗi nguyên liệu, với ba mức {@link Level}. Mua thêm khi còn
 * đồ cũ thì dòng đó thành Còn nhiều với hạn mới; app không theo dõi từng lô. Tên được chuẩn hóa và
 * hạn dùng được điền lúc ghi, còn status được suy ra lúc đọc nên không cần cron job.
 */
@Service
public class InventoryService {

    static final int NEAR_EXPIRY_DAYS = 3;

    private final UserIngredientRepository repo;
    private final IngredientCatalog catalog;

    public InventoryService(UserIngredientRepository repo, IngredientCatalog catalog) {
        this.repo = repo;
        this.catalog = catalog;
    }

    /**
     * Liệt kê nguyên liệu của một người dùng. Lọc theo status đã suy ra lúc đọc, vì hạn dùng trôi
     * qua mà không có ai ghi lại xuống database.
     *
     * @param userId id người dùng
     * @param statusFilter trạng thái cần lọc, null nếu lấy tất cả
     * @return danh sách nguyên liệu dạng DTO
     */
    @Transactional(readOnly = true)
    public List<InventoryItemResponse> list(Long userId, String statusFilter) {
        List<InventoryItemResponse> items = repo.findByUserId(userId).stream()
                .map(this::toResponse)
                .toList();
        return statusFilter == null
                ? items
                : items.stream().filter(i -> statusFilter.equals(i.status())).toList();
    }

    /**
     * Lấy chi tiết một dòng nguyên liệu, chỉ khi thuộc sở hữu đúng người dùng.
     *
     * @param userId id người dùng yêu cầu
     * @param id id dòng nguyên liệu
     * @return DTO nguyên liệu với status đã derived
     * @throws ResourceNotFoundException nếu không tồn tại hoặc không thuộc người dùng này
     */
    @Transactional(readOnly = true)
    public InventoryItemResponse getOne(Long userId, Long id) {
        return toResponse(requireOwned(userId, id));
    }

    /**
     * Thêm một nguyên liệu nhập tay. Đã có thì dòng đó thành Còn nhiều với hạn mới.
     *
     * @param userId id người dùng
     * @param req thông tin nguyên liệu cần thêm
     * @return DTO nguyên liệu sau khi thêm
     */
    @Transactional
    public InventoryItemResponse addItem(Long userId, AddItemRequest req) {
        return toResponse(restock(userId, req, "MANUAL"));
    }

    /**
     * Thêm nhiều nguyên liệu cùng lúc, đánh dấu nguồn {@code IMAGE_RECOGNITION}. Mỗi phần tử
     * áp dụng cùng quy tắc như {@link #addItem}. Kết quả xếp theo tên chuẩn hóa: ghi theo thứ tự
     * cố định để hai yêu cầu đồng thời không khóa chéo nhau.
     *
     * @param userId id người dùng
     * @param items danh sách nguyên liệu cần thêm
     * @return danh sách DTO nguyên liệu sau khi thêm
     */
    @Transactional
    public List<InventoryItemResponse> addBatch(Long userId, List<AddItemRequest> items) {
        return items.stream()
                .sorted(Comparator.comparing(req -> catalog.resolve(req.ingredientName())))
                .map(req -> restock(userId, req, "IMAGE_RECOGNITION"))
                .map(this::toResponse)
                .toList();
    }

    /**
     * Cập nhật một phần một dòng nguyên liệu đã tồn tại, chỉ khi thuộc sở hữu đúng người dùng.
     * Field null trong {@code req} giữ nguyên giá trị cũ.
     *
     * @param userId id người dùng yêu cầu
     * @param id id dòng nguyên liệu cần cập nhật
     * @param req các field cần cập nhật
     * @return DTO nguyên liệu sau khi cập nhật
     * @throws ResourceNotFoundException nếu không tồn tại hoặc không thuộc người dùng này
     */
    @Transactional
    public InventoryItemResponse update(Long userId, Long id, UpdateItemRequest req) {
        UserIngredient item = requireOwned(userId, id);
        if (req.expiryDate() != null) {
            item.setExpiryDate(req.expiryDate());
        }
        if (req.level() != null) {
            item.setLevel(req.level());
        }
        return toResponse(item);
    }

    /**
     * Đổi mức nhiều nguyên liệu, được hết hoặc không đổi gì. Gọi lại cùng nội dung cho cùng kết quả.
     *
     * @return các dòng đã đổi; thứ chưa có trong tủ mà báo hết thì bỏ qua
     */
    @Transactional
    public List<InventoryItemResponse> changeLevels(Long userId, List<LevelChange> changes) {
        return changes.stream()
                .sorted(Comparator.comparing(change -> catalog.resolve(change.ingredientName())))
                .flatMap(change -> changeLevel(userId, change).stream())
                .map(this::toResponse)
                .toList();
    }

    /**
     * Xóa một dòng nguyên liệu, chỉ khi thuộc sở hữu đúng người dùng. Nếu id không tồn tại hoặc
     * không thuộc người dùng → 404 (nhất quán với GET/PATCH; không trả 204 gây hiểu nhầm "đã xóa").
     * Ownership vẫn an toàn: {@code deleteByIdAndUserId} không đụng dữ liệu người khác.
     *
     * @param userId id người dùng yêu cầu
     * @param id id dòng nguyên liệu cần xóa
     * @throws ResourceNotFoundException nếu không có dòng nào bị xóa
     */
    @Transactional
    public void delete(Long userId, Long id) {
        if (repo.deleteByIdAndUserId(id, userId) == 0) {
            throw new ResourceNotFoundException("Không tìm thấy nguyên liệu id=" + id);
        }
    }

    // ---- helpers ----

    private UserIngredient requireOwned(Long userId, Long id) {
        return repo.findByIdAndUserId(id, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy nguyên liệu id=" + id));
    }

    private UserIngredient restock(Long userId, AddItemRequest req, String source) {
        UserIngredient item = lockOrCreate(userId, req.ingredientName(), source);
        item.setLevel(Level.PLENTY);
        item.setExpiryDate(req.expiryDate() != null ? req.expiryDate() : defaultExpiryDate(req.ingredientName()));
        return item;
    }

    private Optional<UserIngredient> changeLevel(Long userId, LevelChange change) {
        String name = change.ingredientName();
        Optional<UserIngredient> found = change.level() == Level.OUT
                ? repo.findForUpdate(userId, catalog.resolve(name))
                : Optional.of(lockOrCreate(userId, name, "MANUAL"));
        found.ifPresent(item -> {
            if (change.expiryDate() != null) {
                item.setExpiryDate(change.expiryDate());
            } else if (item.getLevel() == Level.OUT && change.level() != Level.OUT) {
                item.setExpiryDate(defaultExpiryDate(name));
            }
            item.setLevel(change.level());
        });
        return found;
    }

    /** Dòng mới tạo có mức Còn nhiều và hạn dùng mặc định. */
    private UserIngredient lockOrCreate(Long userId, String name, String source) {
        String normalizedName = catalog.resolve(name);
        repo.insertIfAbsent(userId, name, normalizedName, defaultExpiryDate(name), source);
        return repo.findForUpdate(userId, normalizedName).orElseThrow();
    }

    private LocalDate defaultExpiryDate(String rawIngredientName) {
        Optional<IngredientEntry> entry = catalog.lookup(rawIngredientName);
        Integer shelfDays = entry.map(IngredientEntry::shelfLifeDays).orElse(null);
        if (shelfDays == null) {
            String category = entry.map(IngredientEntry::category).orElse(null);
            shelfDays = DefaultShelfLifeTable.forCategory(category);
        }
        return LocalDate.now().plusDays(shelfDays);
    }

    /** Status chỉ suy ra lúc đọc, không ghi xuống DB. {@code IngredientExpiryScanner} dùng chung ngưỡng này. */
    static String deriveStatus(Level level, LocalDate expiryDate) {
        if (level == Level.OUT) {
            return "USED";
        }
        if (expiryDate == null) {
            return "FRESH";
        }
        LocalDate today = LocalDate.now();
        if (expiryDate.isBefore(today)) {
            return "EXPIRED";
        }
        if (!expiryDate.isAfter(today.plusDays(NEAR_EXPIRY_DAYS))) {
            return "EXPIRING_SOON";
        }
        return "FRESH";
    }

    private InventoryItemResponse toResponse(UserIngredient item) {
        String displayStatus = deriveStatus(item.getLevel(), item.getExpiryDate());
        return new InventoryItemResponse(
                item.getId(), item.getIngredientName(), item.getNormalizedName(),
                item.getQuantity(), item.getUnit(), item.getExpiryDate(),
                item.getSource(), displayStatus, item.getLevel());
    }
}
