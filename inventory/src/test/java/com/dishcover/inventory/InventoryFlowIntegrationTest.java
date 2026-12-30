package com.dishcover.inventory;

import com.dishcover.common.security.JwtService;
import com.dishcover.inventory.entity.Level;
import com.dishcover.inventory.entity.UserIngredient;
import com.dishcover.inventory.repository.UserIngredientRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Inventory Service không tự phát hành JWT (User Service làm việc đó) — test tự ký token bằng
 * cùng JwtService/secret khớp application-test.yml để mô phỏng token thật từ User Service.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class InventoryFlowIntegrationTest {

    private static final String SECRET = "test-secret-at-least-32-chars-long-000";

    @Autowired
    MockMvc mvc;
    @Autowired
    ObjectMapper mapper;
    @Autowired
    UserIngredientRepository repo;
    @Autowired
    JdbcTemplate jdbc;

    private String tokenFor(long userId) {
        return new JwtService(SECRET, 120).issue(userId, "user" + userId + "@test.com", "PRO");
    }

    private String auth(long userId) {
        return "Bearer " + tokenFor(userId);
    }

    @Test
    void noTokenReturns401() throws Exception {
        mvc.perform(get("/inventory/items")).andExpect(status().isUnauthorized());
    }

    @Test
    void addItemNormalizesNameAndComputesDefaultExpiry() throws Exception {
        long uid = System.nanoTime();
        String body = mvc.perform(post("/inventory/items")
                        .header("Authorization", auth(uid))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"ingredientName\":\"Cà chua bi\",\"quantity\":3,\"unit\":\"quả\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.normalizedName").value("ca chua"))
                .andExpect(jsonPath("$.status").value("FRESH"))
                .andExpect(jsonPath("$.expiryDate").isNotEmpty())
                .andExpect(jsonPath("$.quantity").doesNotHaveJsonPath())
                .andExpect(jsonPath("$.unit").doesNotHaveJsonPath())
                .andReturn().getResponse().getContentAsString();
        // Cà chua có shelfLifeDays=7 trong catalog -> expiryDate phải = hôm nay + 7, không phải null/hôm nay
        var node = mapper.readTree(body);
        LocalDate expiry = LocalDate.parse(node.get("expiryDate").asText());
        assertEquals(LocalDate.now().plusDays(7), expiry);
    }

    /** Mua thêm khi còn đồ cũ thì vẫn một dòng, thành Còn nhiều với hạn mới. */
    @Test
    void buyingAgainKeepsOneRowWithNewExpiry() throws Exception {
        long uid = System.nanoTime();
        long id = add(uid, "Trứng gà", LocalDate.now().plusDays(2));

        assertEquals(id, add(uid, "Trứng gà", LocalDate.now().plusDays(10)));

        list(uid).andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].level").value("PLENTY"))
                .andExpect(jsonPath("$[0].expiryDate").value(LocalDate.now().plusDays(10).toString()));
    }

    @Test
    void aliasesShareOneRow() throws Exception {
        long uid = System.nanoTime();
        add(uid, "Cà chua", null);
        add(uid, "Cà chua bi", null);

        list(uid).andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].normalizedName").value("ca chua"))
                .andExpect(jsonPath("$[0].ingredientName").value("Cà chua"));
    }

    /** Matching bản cũ chỉ biết status, nên mức Hết phải hiện thành USED. */
    @Test
    void outItemReportsUsedStatus() throws Exception {
        long uid = System.nanoTime();
        setLevel(uid, add(uid, "Tỏi", null), "OUT")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.level").value("OUT"))
                .andExpect(jsonPath("$.status").value("USED"));
    }

    @Test
    void restockingAnOutItemStartsFresh() throws Exception {
        long uid = System.nanoTime();
        setLevel(uid, add(uid, "Cà chua", LocalDate.now().minusDays(3)), "OUT");

        add(uid, "Cà chua", null);

        list(uid).andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].level").value("PLENTY"))
                .andExpect(jsonPath("$[0].status").value("FRESH"))
                .andExpect(jsonPath("$[0].expiryDate").value(LocalDate.now().plusDays(7).toString()));
    }

    /** "???" chuẩn hóa ra chuỗi rỗng; nếu nhận thì mọi tên như vậy gộp chung một dòng. */
    @Test
    void nameWithoutLettersReturns422() throws Exception {
        long uid = System.nanoTime();
        mvc.perform(post("/inventory/items")
                        .header("Authorization", auth(uid))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"ingredientName\":\"???\"}"))
                .andExpect(status().isUnprocessableEntity());
        list(uid).andExpect(jsonPath("$.length()").value(0));
    }

    /** Hoàn tác và "còn dùng được" gửi kèm hạn dùng. */
    @Test
    void levelsRestoreGivenExpiry() throws Exception {
        long uid = System.nanoTime();
        LocalDate expiry = LocalDate.now().plusDays(4);
        setLevel(uid, add(uid, "Cà chua", expiry), "OUT");

        changeLevels(uid, change("Cà chua", "LOW", expiry)).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].level").value("LOW"))
                .andExpect(jsonPath("$[0].expiryDate").value(expiry.toString()));
    }

    @Test
    void levelsKeepExpiryWhenOnlyLevelChanges() throws Exception {
        long uid = System.nanoTime();
        LocalDate expiry = LocalDate.now().plusDays(4);
        add(uid, "Cà chua", expiry);

        changeLevels(uid, change("Cà chua bi", "LOW", null)).andExpect(status().isOk());

        list(uid).andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].level").value("LOW"))
                .andExpect(jsonPath("$[0].expiryDate").value(expiry.toString()));
    }

    @Test
    void levelsGiveNewExpiryWhenRestocked() throws Exception {
        long uid = System.nanoTime();
        setLevel(uid, add(uid, "Cà chua", LocalDate.now().minusDays(4)), "OUT");

        changeLevels(uid, change("Cà chua", "PLENTY", null)).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].expiryDate").value(LocalDate.now().plusDays(7).toString()));
    }

    /** Câu hỏi sau khi nấu có cả nguyên liệu chưa từng nằm trong tủ. */
    @Test
    void levelsCreateMissingItem() throws Exception {
        long uid = System.nanoTime();

        changeLevels(uid, change("Cà chua", "LOW", null)).andExpect(status().isOk());

        list(uid).andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].level").value("LOW"))
                .andExpect(jsonPath("$[0].expiryDate").value(LocalDate.now().plusDays(7).toString()));
    }

    /** Muối, đường, dầu ăn được coi là có sẵn khi tủ chưa có dòng nào, nên phải nhớ là đã hết. */
    @Test
    void levelsRememberMissingItemMarkedOut() throws Exception {
        long uid = System.nanoTime();

        changeLevels(uid, change("Muối", "OUT", null)).andExpect(status().isOk());

        list(uid).andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].level").value("OUT"))
                .andExpect(jsonPath("$[0].status").value("USED"));
    }

    @Test
    void levelsAreRepeatable() throws Exception {
        long uid = System.nanoTime();
        add(uid, "Tỏi", null);
        String[] changes = {change("Tỏi", "OUT", null), change("Cà chua", "LOW", null)};

        changeLevels(uid, changes);
        String once = list(uid).andReturn().getResponse().getContentAsString();
        changeLevels(uid, changes);

        assertEquals(once, list(uid).andReturn().getResponse().getContentAsString());
    }

    @Test
    void levelsNeverTouchAnotherUser() throws Exception {
        long owner = System.nanoTime();
        add(owner, "Cà chua", null);

        changeLevels(owner + 1, change("Cà chua", "OUT", null));

        list(owner).andExpect(jsonPath("$[0].level").value("PLENTY"));
    }

    @Test
    void levelsRejectWholeRequestOnBadName() throws Exception {
        long uid = System.nanoTime();
        add(uid, "Cà chua", null);

        changeLevels(uid, change("Cà chua", "OUT", null), change("???", "LOW", null))
                .andExpect(status().isUnprocessableEntity());

        list(uid).andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].level").value("PLENTY"));
    }

    @Test
    void deletingUserAlsoClearsLegacyCopy() throws Exception {
        long uid = System.nanoTime();
        add(uid, "Tỏi", null);
        jdbc.update("INSERT INTO inventory_service.user_ingredients_legacy (user_id) VALUES (?), (?)", uid, uid + 1);

        mvc.perform(delete("/internal/users/" + uid + "/items").header("X-Internal-Secret", "test-internal-secret"))
                .andExpect(status().isNoContent());

        list(uid).andExpect(jsonPath("$.length()").value(0));
        assertEquals(List.of(uid + 1), jdbc.queryForList(
                "SELECT user_id FROM inventory_service.user_ingredients_legacy WHERE user_id IN (?, ?)",
                Long.class, uid, uid + 1));
    }

    private ResultActions list(long uid) throws Exception {
        return mvc.perform(get("/inventory/items").header("Authorization", auth(uid))).andExpect(status().isOk());
    }

    private ResultActions changeLevels(long uid, String... changes) throws Exception {
        return mvc.perform(patch("/inventory/items/levels")
                .header("Authorization", auth(uid))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"items\":[" + String.join(",", changes) + "]}"));
    }

    private static String change(String name, String level, LocalDate expiry) {
        return "{\"ingredientName\":\"" + name + "\",\"level\":\"" + level + "\",\"expiryDate\":"
                + (expiry == null ? "null" : "\"" + expiry + "\"") + "}";
    }

    private ResultActions setLevel(long uid, long id, String level) throws Exception {
        return mvc.perform(patch("/inventory/items/" + id)
                .header("Authorization", auth(uid))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"level\":\"" + level + "\"}"));
    }

    private long add(long uid, String name, LocalDate expiry) throws Exception {
        String date = expiry == null ? "null" : "\"" + expiry + "\"";
        String body = mvc.perform(post("/inventory/items")
                        .header("Authorization", auth(uid))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"ingredientName\":\"" + name + "\",\"expiryDate\":" + date + "}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return mapper.readTree(body).get("id").asLong();
    }

    @Test
    void getUpdateDeleteScopedToOwner() throws Exception {
        long owner = System.nanoTime();
        long stranger = owner + 1;

        String created = mvc.perform(post("/inventory/items")
                        .header("Authorization", auth(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"ingredientName\":\"Tỏi\",\"quantity\":1}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        long id = mapper.readTree(created).get("id").asLong();

        // Stranger không thấy được item của owner -> 404 (không phải 403, tránh lộ tồn tại)
        mvc.perform(get("/inventory/items/" + id).header("Authorization", auth(stranger)))
                .andExpect(status().isNotFound());

        // Owner đánh dấu đã hết
        mvc.perform(patch("/inventory/items/" + id)
                        .header("Authorization", auth(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"level\":\"OUT\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("USED"));

        // Stranger không xóa được item của owner -> 404 (nhất quán với GET/PATCH, không còn 204 giả)
        mvc.perform(delete("/inventory/items/" + id).header("Authorization", auth(stranger)))
                .andExpect(status().isNotFound());

        // Item của owner vẫn còn nguyên (chứng minh xóa "hụt" ở trên không ảnh hưởng ownership)
        mvc.perform(get("/inventory/items/" + id).header("Authorization", auth(owner)))
                .andExpect(status().isOk());

        // Owner xóa thật -> 204, và sau đó không còn (happy path + xóa lần nữa -> 404)
        mvc.perform(delete("/inventory/items/" + id).header("Authorization", auth(owner)))
                .andExpect(status().isNoContent());
        mvc.perform(delete("/inventory/items/" + id).header("Authorization", auth(owner)))
                .andExpect(status().isNotFound());
    }

    @Test
    void expiredItemDerivesStatusWithoutCron() throws Exception {
        long uid = System.nanoTime();
        String created = mvc.perform(post("/inventory/items")
                        .header("Authorization", auth(uid))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"ingredientName\":\"Sữa tươi\",\"quantity\":1,"
                                + "\"expiryDate\":\"" + LocalDate.now().minusDays(1) + "\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("EXPIRED"))
                .andReturn().getResponse().getContentAsString();
        long id = mapper.readTree(created).get("id").asLong();

        // Đọc lại vẫn EXPIRED dù DB lưu gì — derived tại thời điểm đọc
        mvc.perform(get("/inventory/items/" + id).header("Authorization", auth(uid)))
                .andExpect(jsonPath("$.status").value("EXPIRED"));
    }

    @Test
    void batchAddWorksForImageRecognitionFlow() throws Exception {
        long uid = System.nanoTime();
        mvc.perform(post("/inventory/items/batch")
                        .header("Authorization", auth(uid))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"items\":[{\"ingredientName\":\"Cà rốt\",\"quantity\":2},"
                                + "{\"ingredientName\":\"Khoai tây\",\"quantity\":4}]}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].normalizedName").value("ca rot"))
                .andExpect(jsonPath("$[1].normalizedName").value("khoai tay"));
    }

    @Test
    void statusFilterUsesDerivedStatus() throws Exception {
        long uid = System.nanoTime();
        // Dòng thêm từ lâu, không ai sửa lại kể từ khi quá hạn.
        UserIngredient stale = new UserIngredient(uid, "Sữa tươi", "sua tuoi",
                LocalDate.now().minusDays(30), "MANUAL", Level.PLENTY);
        repo.save(stale);

        mvc.perform(get("/inventory/items?status=EXPIRED").header("Authorization", auth(uid)))
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].status").value("EXPIRED"));

        mvc.perform(get("/inventory/items?status=FRESH").header("Authorization", auth(uid)))
                .andExpect(jsonPath("$.length()").value(0));
    }
}
