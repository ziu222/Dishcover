package com.dishcover.recipe.exception;

import com.dishcover.common.exception.ApiError;
import com.dishcover.common.exception.CommonExceptionHandler;
import com.dishcover.recipe.image.InvalidRecipeImageException;
import org.springframework.data.mapping.PropertyReferenceException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** Kế thừa toàn bộ xử lý lỗi chung, thêm các lỗi riêng của Recipe Service. */
@RestControllerAdvice
public class GlobalExceptionHandler extends CommonExceptionHandler {

    /** Ảnh upload sai định dạng/quá lớn — lỗi dữ liệu người dùng gửi, không phải lỗi hệ thống. */
    @ExceptionHandler(InvalidRecipeImageException.class)
    public ResponseEntity<ApiError> handleInvalidImage(InvalidRecipeImageException ex) {
        // Dung lai build() cua lop cha de co traceId nhat quan voi moi loi khac trong he thong.
        return build(HttpStatus.UNPROCESSABLE_ENTITY, "INVALID_IMAGE", ex.getMessage());
    }

    /** {@code ?sort=} trỏ vào trường không có. */
    @ExceptionHandler(PropertyReferenceException.class)
    public ResponseEntity<ApiError> handleInvalidSort(PropertyReferenceException ex) {
        return build(HttpStatus.BAD_REQUEST, "INVALID_SORT", "Không sắp xếp được theo " + ex.getPropertyName());
    }

    /** Hai người cùng sửa một món: người lưu sau phải biết, không ghi đè im lặng. */
    @ExceptionHandler(ObjectOptimisticLockingFailureException.class)
    public ResponseEntity<ApiError> handleStaleUpdate(ObjectOptimisticLockingFailureException ex) {
        return build(HttpStatus.CONFLICT, "CONFLICT", "Công thức vừa được người khác sửa. Hãy tải lại rồi thử lại.");
    }
}
