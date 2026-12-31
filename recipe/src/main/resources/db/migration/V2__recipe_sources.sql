-- Nguồn và thời gian chi tiết của món trong danh mục. NULL ở món không thuộc danh mục có phiên bản.
ALTER TABLE recipes
  ADD COLUMN prep_time_minutes INTEGER,    -- sơ chế và chờ
  ADD COLUMN cooking_time_minutes INTEGER,
  ADD COLUMN sources JSONB,
  ADD COLUMN source_note TEXT,
  ADD COLUMN catalog_version TEXT;         -- đổi giá trị trong file seed thì lần nạp sau ghi đè món
