package com.ninepaws.backend.controllers;

import com.ninepaws.backend.dtos.category.CategoryResponse;
import com.ninepaws.backend.dtos.category.CreateCategoryRequest;
import com.ninepaws.backend.dtos.category.UpdateCategoryRequest;
import com.ninepaws.backend.dtos.response.base.SingleResponse;
import com.ninepaws.backend.dtos.response.base.SuccessResponse;
import com.ninepaws.backend.enums.TransactionType;
import com.ninepaws.backend.security.SecurityUtils;
import com.ninepaws.backend.services.CategoryService;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/categories")
@RequiredArgsConstructor
public class CategoryController extends AbstractBaseController {

  private final CategoryService categoryService;

  @GetMapping
  public ResponseEntity<SingleResponse<List<CategoryResponse>>> getCategories(
      @RequestParam(required = false) TransactionType type,
      @RequestParam(required = false) Boolean isPopular,
      @RequestParam(required = false) String keyword) {
    UUID currentUserId = SecurityUtils.getCurrentUserId();
    return success(
        categoryService.getCategories(currentUserId, type, isPopular, keyword),
        "Lấy danh sách danh mục thành công");
  }

  @PostMapping
  public ResponseEntity<SingleResponse<CategoryResponse>> createCategory(
      @Valid @RequestBody CreateCategoryRequest request) {
    UUID currentUserId = SecurityUtils.getCurrentUserId();
    return created(
        categoryService.createCategory(currentUserId, request), "Tạo danh mục mới thành công");
  }

  @PutMapping("/{id}")
  public ResponseEntity<SingleResponse<CategoryResponse>> updateCategory(
      @PathVariable UUID id, @Valid @RequestBody UpdateCategoryRequest request) {
    UUID currentUserId = SecurityUtils.getCurrentUserId();
    return success(
        categoryService.updateCategory(currentUserId, id, request), "Cập nhật danh mục thành công");
  }

  @DeleteMapping("/{id}")
  public ResponseEntity<SuccessResponse> deleteCategory(@PathVariable UUID id) {
    UUID currentUserId = SecurityUtils.getCurrentUserId();
    categoryService.deleteCategory(currentUserId, id);
    return success("Xóa danh mục thành công");
  }
}
