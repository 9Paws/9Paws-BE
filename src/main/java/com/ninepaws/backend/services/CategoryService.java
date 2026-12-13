package com.ninepaws.backend.services;

import com.ninepaws.backend.dtos.category.CategoryResponse;
import com.ninepaws.backend.dtos.category.CreateCategoryRequest;
import com.ninepaws.backend.dtos.category.UpdateCategoryRequest;
import com.ninepaws.backend.enums.TransactionType;
import java.util.List;
import java.util.UUID;

public interface CategoryService {
  List<CategoryResponse> getCategories(
      UUID userId, TransactionType type, Boolean isPopular, String keyword);

  CategoryResponse createCategory(UUID userId, CreateCategoryRequest request);

  CategoryResponse updateCategory(UUID userId, UUID categoryId, UpdateCategoryRequest request);

  void deleteCategory(UUID userId, UUID categoryId);
}
