-- Mỗi nguyên liệu còn một dòng với ba mức. quantity, unit, status ngừng dùng, sẽ xóa ở lần nâng cấp sau.
CREATE TABLE user_ingredients_legacy AS SELECT * FROM user_ingredients;
ALTER TABLE user_ingredients ADD COLUMN level VARCHAR(10) NOT NULL DEFAULT 'PLENTY';
ALTER TABLE user_ingredients ADD COLUMN version BIGINT NOT NULL DEFAULT 0;
UPDATE user_ingredients SET level = 'OUT' WHERE status = 'USED';
-- Giữ một dòng: lô còn hạn gần nhất, rồi lô quá hạn mới nhất, cuối cùng mới tới lô đã hết.
DELETE FROM user_ingredients WHERE id NOT IN (
  SELECT id FROM (
    SELECT id, ROW_NUMBER() OVER (
      PARTITION BY user_id, normalized_name
      ORDER BY
        CASE WHEN level = 'OUT' THEN 2
             WHEN expiry_date < CURRENT_DATE THEN 1
             ELSE 0 END,
        CASE WHEN level <> 'OUT' AND (expiry_date IS NULL OR expiry_date >= CURRENT_DATE)
             THEN COALESCE(expiry_date, DATE '9999-12-31') END,
        expiry_date DESC, id DESC) AS rn
    FROM user_ingredients) ranked
  WHERE rn = 1);
ALTER TABLE user_ingredients ADD CONSTRAINT ck_user_ingredients_level CHECK (level IN ('PLENTY', 'LOW', 'OUT'));
ALTER TABLE user_ingredients ADD CONSTRAINT ux_user_ingredients_name UNIQUE (user_id, normalized_name);
