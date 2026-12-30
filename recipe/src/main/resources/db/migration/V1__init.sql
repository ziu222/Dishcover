-- Công thức nấu ăn, chuyển từ MongoDB. Mã giữ nguyên vì Matching đang lưu mã này trong lịch sử và embedding.
CREATE TABLE recipes (
  id VARCHAR(64) PRIMARY KEY,
  name TEXT NOT NULL,
  normalized_name TEXT NOT NULL,           -- bỏ dấu, lowercase, dùng để tìm theo tên
  slug TEXT NOT NULL,
  cook_time_minutes INTEGER NOT NULL,
  difficulty VARCHAR(10) CHECK (difficulty IN ('EASY', 'MEDIUM', 'HARD')),
  dish_type VARCHAR(20) CHECK (dish_type IN ('MAIN', 'SOUP', 'VEGETABLE', 'ONE_DISH')), -- NULL: chưa phân loại
  servings INTEGER CHECK (servings >= 1),  -- NULL: không rõ, khi đó nutrition cũng NULL
  tags TEXT[] NOT NULL DEFAULT '{}',
  dietary_flags TEXT[] NOT NULL DEFAULT '{}',
  ingredients JSONB NOT NULL,
  steps JSONB NOT NULL,
  nutrition JSONB,
  image_url TEXT,
  video_url TEXT,
  version BIGINT NOT NULL,                 -- tăng 1 mỗi lần nội dung đổi
  created_at TIMESTAMPTZ NOT NULL,
  updated_at TIMESTAMPTZ NOT NULL
);
