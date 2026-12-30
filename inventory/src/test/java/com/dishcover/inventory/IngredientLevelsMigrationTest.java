package com.dishcover.inventory;

import org.h2.tools.RunScript;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Chạy chính hai file migration trên dữ liệu kiểu cũ (nhiều lô mỗi nguyên liệu). Các test khác tắt
 * Flyway nên không chạm tới bước chuyển dữ liệu này.
 */
class IngredientLevelsMigrationTest {

    private Connection db;

    @BeforeEach
    void migrateOldLots() throws Exception {
        db = DriverManager.getConnection("jdbc:h2:mem:levels;MODE=PostgreSQL;NON_KEYWORDS=VALUE,TYPE");
        run(migration("V1__init.sql"));
        run("""
                INSERT INTO user_ingredients (user_id, ingredient_name, normalized_name, expiry_date, status) VALUES
                (1, 'con han gan', 'a', CURRENT_DATE + 2, 'FRESH'),
                (1, 'con han xa', 'a', CURRENT_DATE + 9, 'FRESH'),
                (1, 'qua han', 'a', CURRENT_DATE - 1, 'FRESH'),
                (1, 'da dung', 'a', CURRENT_DATE + 1, 'USED'),
                (1, 'qua han lau', 'b', CURRENT_DATE - 9, 'FRESH'),
                (1, 'moi qua han', 'b', CURRENT_DATE - 1, 'FRESH'),
                (1, 'da dung', 'c', CURRENT_DATE + 1, 'USED'),
                (1, 'khong han', 'd', NULL, 'FRESH'),
                (1, 'co han', 'd', CURRENT_DATE + 5, 'FRESH'),
                (2, 'nguoi khac', 'a', CURRENT_DATE + 7, 'FRESH');
                """);
        run(migration("V2__ingredient_levels.sql"));
    }

    @AfterEach
    void close() throws SQLException {
        db.close();
    }

    @Test
    void keepsTheMostUsefulLotOfEachIngredient() throws SQLException {
        assertEquals(List.of(
                "1 1 a con han gan PLENTY",
                "6 1 b moi qua han PLENTY",
                "7 1 c da dung OUT",
                "9 1 d co han PLENTY",
                "10 2 a nguoi khac PLENTY"), rows("""
                SELECT id || ' ' || user_id || ' ' || normalized_name || ' ' || ingredient_name || ' ' || level
                FROM user_ingredients ORDER BY user_id, normalized_name"""));
    }

    @Test
    void copiesEveryOldRow() throws SQLException {
        assertEquals(List.of("10"), rows("SELECT COUNT(*) FROM user_ingredients_legacy"));
    }

    @Test
    void rejectsSecondRowForSameIngredient() {
        assertThrows(SQLException.class, () -> run("""
                INSERT INTO user_ingredients (user_id, ingredient_name, normalized_name) VALUES (2, 'x', 'a');
                """));
    }

    private void run(String sql) throws SQLException {
        RunScript.execute(db, new StringReader(sql));
    }

    private List<String> rows(String sql) throws SQLException {
        List<String> rows = new ArrayList<>();
        try (var statement = db.createStatement(); var result = statement.executeQuery(sql)) {
            while (result.next()) {
                rows.add(result.getString(1));
            }
        }
        return rows;
    }

    /** H2 không có tên kiểu TIMESTAMPTZ của Postgres. */
    private String migration(String file) throws IOException {
        try (var in = getClass().getResourceAsStream("/db/migration/" + file)) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8)
                    .replace("TIMESTAMPTZ", "TIMESTAMP WITH TIME ZONE");
        }
    }
}
