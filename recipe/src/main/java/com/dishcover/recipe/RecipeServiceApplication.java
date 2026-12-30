package com.dishcover.recipe;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Điểm khởi động Recipe Service — microservice CRUD công thức nấu ăn, lưu dữ liệu ở schema
 * {@code recipe_service} của PostgreSQL (CLAUDE.md mục 3).
 */
@SpringBootApplication
public class RecipeServiceApplication {

    /**
     * Khởi chạy Spring Boot application context của Recipe Service.
     *
     * @param args tham số dòng lệnh truyền vào ứng dụng
     */
    public static void main(String[] args) {
        SpringApplication.run(RecipeServiceApplication.class, args);
    }
}
