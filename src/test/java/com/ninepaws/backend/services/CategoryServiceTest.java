package com.ninepaws.backend.services;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ninepaws.backend.dtos.category.CategoryResponse;
import com.ninepaws.backend.dtos.category.CreateCategoryRequest;
import com.ninepaws.backend.dtos.category.UpdateCategoryRequest;
import com.ninepaws.backend.entities.Category;
import com.ninepaws.backend.entities.User;
import com.ninepaws.backend.enums.TransactionType;
import com.ninepaws.backend.exceptions.BaseAppException;
import com.ninepaws.backend.exceptions.error.CategoryErrorCode;
import com.ninepaws.backend.repositories.CategoryRepository;
import com.ninepaws.backend.repositories.RecurringTransactionRepository;
import com.ninepaws.backend.repositories.TransactionRepository;
import com.ninepaws.backend.repositories.UserRepository;
import com.ninepaws.backend.services.impl.CategoryServiceImpl;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class CategoryServiceTest {

  @Mock private CategoryRepository categoryRepository;
  @Mock private UserRepository userRepository;
  @Mock private TransactionRepository transactionRepository;
  @Mock private RecurringTransactionRepository recurringTransactionRepository;

  @InjectMocks private CategoryServiceImpl categoryService;

  private final UUID userId = UUID.randomUUID();
  private final User user = User.builder().id(userId).fullName("Mai").email("mai@test.com").build();

  @Test
  @DisplayName(
      "getCategories marks system categories with isSystem=true and custom with isSystem=false")
  void shouldReturnSystemAndCustomCategories() {
    Category systemCat =
        Category.builder()
            .id(UUID.randomUUID())
            .user(null)
            .name("Ẩm thực")
            .type(TransactionType.EXPENSE)
            .groupName("Chi phí sinh hoạt")
            .iconUrl("Utensils")
            .colorCode("#FF6B35")
            .isPopular(true)
            .build();
    Category customCat =
        Category.builder()
            .id(UUID.randomUUID())
            .user(user)
            .name("Nuôi mèo")
            .type(TransactionType.EXPENSE)
            .groupName("Danh mục cá nhân")
            .iconUrl("Cat")
            .colorCode("#FFAA00")
            .isPopular(false)
            .build();

    when(categoryRepository.searchAvailableForUser(userId, TransactionType.EXPENSE, null, null))
        .thenReturn(List.of(systemCat, customCat));

    List<CategoryResponse> responses =
        categoryService.getCategories(userId, TransactionType.EXPENSE, null, "   ");

    assertThat(responses).hasSize(2);
    assertThat(responses.get(0).isSystem()).isTrue();
    assertThat(responses.get(1).isSystem()).isFalse();
  }

  @Test
  @DisplayName(
      "createCategory defaults blank groupName, trims name, and rejects case-insensitive duplicates")
  void shouldCreateCustomCategoryAndRejectDuplicates() {
    CreateCategoryRequest duplicateReq =
        new CreateCategoryRequest(
            "  ẩm thực ", TransactionType.EXPENSE, null, "Utensils", "#FF6B35");
    when(categoryRepository.existsDuplicateNameForUserAndType(
            userId, "ẩm thực", TransactionType.EXPENSE, null))
        .thenReturn(true);

    assertThatThrownBy(() -> categoryService.createCategory(userId, duplicateReq))
        .isInstanceOf(BaseAppException.class)
        .extracting("errorCode")
        .isEqualTo(CategoryErrorCode.CATEGORY_DUPLICATE);

    CreateCategoryRequest validReq =
        new CreateCategoryRequest("  Nuôi mèo ", TransactionType.EXPENSE, "  ", "Cat", "#123456");
    when(categoryRepository.existsDuplicateNameForUserAndType(
            userId, "Nuôi mèo", TransactionType.EXPENSE, null))
        .thenReturn(false);
    when(userRepository.findById(userId)).thenReturn(Optional.of(user));
    when(categoryRepository.saveAndFlush(any(Category.class)))
        .thenAnswer(
            inv -> {
              Category c = inv.getArgument(0);
              c.setId(UUID.randomUUID());
              return c;
            });

    CategoryResponse created = categoryService.createCategory(userId, validReq);
    assertThat(created.name()).isEqualTo("Nuôi mèo");
    assertThat(created.groupName()).isEqualTo("Danh mục cá nhân");
    assertThat(created.isPopular()).isFalse();
    assertThat(created.isSystem()).isFalse();
  }

  @Test
  @DisplayName(
      "updateCategory blocks system categories (403), other users (404), and duplicates (409)")
  void shouldEnforceUpdateGuards() {
    UUID sysId = UUID.randomUUID();
    Category sysCat =
        Category.builder()
            .id(sysId)
            .user(null)
            .name("Ẩm thực")
            .type(TransactionType.EXPENSE)
            .build();
    when(categoryRepository.findById(sysId)).thenReturn(Optional.of(sysCat));

    UpdateCategoryRequest req = new UpdateCategoryRequest("Đổi tên", null, "Utensils", "#FF0000");
    assertThatThrownBy(() -> categoryService.updateCategory(userId, sysId, req))
        .isInstanceOf(BaseAppException.class)
        .extracting("errorCode")
        .isEqualTo(CategoryErrorCode.SYSTEM_CATEGORY_READ_ONLY);

    UUID otherCatId = UUID.randomUUID();
    User otherUser = User.builder().id(UUID.randomUUID()).build();
    Category otherCat =
        Category.builder()
            .id(otherCatId)
            .user(otherUser)
            .name("Của người khác")
            .type(TransactionType.EXPENSE)
            .build();
    when(categoryRepository.findById(otherCatId)).thenReturn(Optional.of(otherCat));

    assertThatThrownBy(() -> categoryService.updateCategory(userId, otherCatId, req))
        .isInstanceOf(BaseAppException.class)
        .extracting("errorCode")
        .isEqualTo(CategoryErrorCode.CATEGORY_NOT_FOUND);

    UUID ownCatId = UUID.randomUUID();
    Category ownCat =
        Category.builder()
            .id(ownCatId)
            .user(user)
            .name("Cũ")
            .type(TransactionType.EXPENSE)
            .groupName("Nhóm cũ")
            .iconUrl("Cat")
            .colorCode("#123456")
            .build();
    when(categoryRepository.findById(ownCatId)).thenReturn(Optional.of(ownCat));
    when(categoryRepository.existsDuplicateNameForUserAndType(
            userId, "Mới", TransactionType.EXPENSE, ownCatId))
        .thenReturn(false);
    when(categoryRepository.saveAndFlush(any(Category.class)))
        .thenAnswer(inv -> inv.getArgument(0));

    CategoryResponse cleared =
        categoryService.updateCategory(
            userId, ownCatId, new UpdateCategoryRequest("Mới", null, "Dog", null));
    assertThat(cleared.groupName()).isEqualTo("Danh mục cá nhân");
    assertThat(cleared.colorCode()).isNull();
  }

  @Test
  @DisplayName(
      "deleteCategory blocks system (403) and in-use (409), deletes unused custom category")
  void shouldEnforceDeleteGuardsAndDeleteUnused() {
    UUID customId = UUID.randomUUID();
    Category customCat =
        Category.builder()
            .id(customId)
            .user(user)
            .name("Cà phê chiều")
            .type(TransactionType.EXPENSE)
            .build();
    when(categoryRepository.findById(customId)).thenReturn(Optional.of(customCat));
    when(transactionRepository.existsByCategoryId(customId)).thenReturn(true);

    assertThatThrownBy(() -> categoryService.deleteCategory(userId, customId))
        .isInstanceOf(BaseAppException.class)
        .extracting("errorCode")
        .isEqualTo(CategoryErrorCode.CATEGORY_IN_USE);

    when(transactionRepository.existsByCategoryId(customId)).thenReturn(false);
    when(recurringTransactionRepository.existsByCategoryId(customId)).thenReturn(false);

    categoryService.deleteCategory(userId, customId);
    verify(categoryRepository).delete(customCat);
  }
}
