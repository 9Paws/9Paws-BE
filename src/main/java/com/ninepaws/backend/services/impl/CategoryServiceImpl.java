package com.ninepaws.backend.services.impl;

import com.ninepaws.backend.dtos.category.CategoryResponse;
import com.ninepaws.backend.dtos.category.CreateCategoryRequest;
import com.ninepaws.backend.dtos.category.UpdateCategoryRequest;
import com.ninepaws.backend.entities.Category;
import com.ninepaws.backend.entities.User;
import com.ninepaws.backend.enums.TransactionType;
import com.ninepaws.backend.exceptions.BaseAppException;
import com.ninepaws.backend.exceptions.error.CategoryErrorCode;
import com.ninepaws.backend.exceptions.error.UserErrorCode;
import com.ninepaws.backend.repositories.CategoryRepository;
import com.ninepaws.backend.repositories.RecurringTransactionRepository;
import com.ninepaws.backend.repositories.TransactionRepository;
import com.ninepaws.backend.repositories.UserRepository;
import com.ninepaws.backend.services.CategoryService;
import com.ninepaws.backend.utils.QueryUtils;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
public class CategoryServiceImpl implements CategoryService {

  private static final String DEFAULT_CUSTOM_GROUP = "Danh mục cá nhân";

  private final CategoryRepository categoryRepository;
  private final UserRepository userRepository;
  private final TransactionRepository transactionRepository;
  private final RecurringTransactionRepository recurringTransactionRepository;

  @Override
  @Transactional(readOnly = true)
  public List<CategoryResponse> getCategories(
      UUID userId, TransactionType type, Boolean isPopular, String keyword) {
    String normalizedKeyword = QueryUtils.normalizeAndEscapeLike(keyword);
    return categoryRepository
        .searchAvailableForUser(userId, type, isPopular, normalizedKeyword)
        .stream()
        .map(CategoryResponse::from)
        .toList();
  }

  @Override
  @Transactional
  public CategoryResponse createCategory(UUID userId, CreateCategoryRequest request) {
    String trimmedName = request.name().trim();
    if (categoryRepository.existsDuplicateNameForUserAndType(
        userId, trimmedName, request.type(), null)) {
      throw new BaseAppException(CategoryErrorCode.CATEGORY_DUPLICATE);
    }

    User user =
        userRepository
            .findById(userId)
            .orElseThrow(() -> new BaseAppException(UserErrorCode.USER_NOT_FOUND));

    String groupName =
        (request.groupName() == null || request.groupName().isBlank())
            ? DEFAULT_CUSTOM_GROUP
            : request.groupName().trim();

    Category category =
        Category.builder()
            .user(user)
            .name(trimmedName)
            .type(request.type())
            .groupName(groupName)
            .iconUrl(request.iconUrl().trim())
            .colorCode(request.colorCode())
            .isPopular(false)
            .build();

    Category saved = categoryRepository.saveAndFlush(category);
    log.info("Created custom category id={} for user={}", saved.getId(), userId);
    return CategoryResponse.from(saved);
  }

  @Override
  @Transactional
  public CategoryResponse updateCategory(
      UUID userId, UUID categoryId, UpdateCategoryRequest request) {
    Category category = findOwnedCustomCategoryOrThrow(categoryId, userId);

    String trimmedName = request.name().trim();
    if (categoryRepository.existsDuplicateNameForUserAndType(
        userId, trimmedName, category.getType(), categoryId)) {
      throw new BaseAppException(CategoryErrorCode.CATEGORY_DUPLICATE);
    }

    category.setName(trimmedName);
    category.setGroupName(
        (request.groupName() == null || request.groupName().isBlank())
            ? DEFAULT_CUSTOM_GROUP
            : request.groupName().trim());
    category.setIconUrl(request.iconUrl().trim());
    category.setColorCode(request.colorCode());

    Category saved = categoryRepository.saveAndFlush(category);
    return CategoryResponse.from(saved);
  }

  @Override
  @Transactional
  public void deleteCategory(UUID userId, UUID categoryId) {
    Category category = findOwnedCustomCategoryOrThrow(categoryId, userId);

    if (transactionRepository.existsByCategoryId(categoryId)
        || recurringTransactionRepository.existsByCategoryId(categoryId)) {
      throw new BaseAppException(CategoryErrorCode.CATEGORY_IN_USE);
    }

    categoryRepository.delete(category);
    log.info("Deleted custom category id={} for user={}", categoryId, userId);
  }

  private Category findOwnedCustomCategoryOrThrow(UUID categoryId, UUID userId) {
    Category category =
        categoryRepository
            .findById(categoryId)
            .orElseThrow(() -> new BaseAppException(CategoryErrorCode.CATEGORY_NOT_FOUND));

    if (category.getUser() == null) {
      throw new BaseAppException(CategoryErrorCode.SYSTEM_CATEGORY_READ_ONLY);
    }
    if (!category.getUser().getId().equals(userId)) {
      throw new BaseAppException(CategoryErrorCode.CATEGORY_NOT_FOUND);
    }
    return category;
  }
}
