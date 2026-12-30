ALTER TABLE notifications ADD COLUMN source_expiry_date DATE;
-- Lấy hạn dùng từ nội dung cũ để thông báo đã gửi không bị gửi lại.
UPDATE notifications SET source_expiry_date =
  COALESCE(CAST(substring(message FROM '\d{4}-\d{2}-\d{2}$') AS DATE), CAST(created_at AS DATE));
ALTER TABLE notifications ALTER COLUMN source_expiry_date SET NOT NULL;

DROP INDEX ux_notifications_dedup;
CREATE UNIQUE INDEX ux_notifications_dedup
  ON notifications (user_id, source_inventory_item_id, type, source_expiry_date);
