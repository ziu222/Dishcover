-- Bảng này do Flyway tạo trên Postgres, không có entity nên Hibernate không dựng cho test.
CREATE TABLE IF NOT EXISTS inventory_service.user_ingredients_legacy (user_id BIGINT NOT NULL);
