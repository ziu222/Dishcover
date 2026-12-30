package com.dishcover.matching.exception;

import java.util.List;

/** Gom nhóm các exception nghiệp vụ riêng của Matching Service (namespace, không khởi tạo được). */
public final class ApiExceptions {

    private ApiExceptions() {
    }

    /** 503 — Inventory/Recipe/User Service không phản hồi được sau khi circuit breaker fallback. */
    public static class UpstreamUnavailableException extends RuntimeException {
        /**
         * @param message thông báo lỗi trả về client, mô tả service ngoài nào đang không khả dụng
         */
        public UpstreamUnavailableException(String message) {
            super(message);
        }
    }

    /** 422 — hồ sơ có dị ứng/chế độ ăn hệ thống không hiểu, nên không thể lọc an toàn. */
    public static class DietProfileUnrecognizedException extends RuntimeException {
        /**
         * @param values các mục chưa nhận ra, giữ nguyên văn người dùng đã khai
         */
        public DietProfileUnrecognizedException(List<String> values) {
            super("Hồ sơ ăn uống có mục chưa nhận ra: " + String.join(", ", values)
                    + ". Hãy xóa và chọn lại ở Tài khoản.");
        }
    }
}
