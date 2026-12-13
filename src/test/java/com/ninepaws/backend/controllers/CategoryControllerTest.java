package com.ninepaws.backend.controllers;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ninepaws.backend.dtos.category.CategoryResponse;
import com.ninepaws.backend.enums.TransactionType;
import com.ninepaws.backend.exceptions.BaseAppException;
import com.ninepaws.backend.exceptions.GlobalExceptionHandler;
import com.ninepaws.backend.exceptions.error.CategoryErrorCode;
import com.ninepaws.backend.security.UserPrincipal;
import com.ninepaws.backend.services.CategoryService;
import java.time.Instant;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

@ExtendWith(MockitoExtension.class)
class CategoryControllerTest {

  @Mock private CategoryService categoryService;

  @InjectMocks private CategoryController categoryController;

  private MockMvc mockMvc;
  private UUID userId;

  @BeforeEach
  void setUp() {
    mockMvc =
        MockMvcBuilders.standaloneSetup(categoryController)
            .setControllerAdvice(new GlobalExceptionHandler())
            .build();
    userId = UUID.randomUUID();
    UserPrincipal principal =
        new UserPrincipal(userId, "mai@test.com", "pass", true, Collections.emptyList());
    SecurityContextHolder.getContext()
        .setAuthentication(
            new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities()));
  }

  @AfterEach
  void tearDown() {
    SecurityContextHolder.clearContext();
  }

  @Test
  @DisplayName("GET & POST /api/v1/categories work and reject invalid HEX color")
  void shouldListCreateAndValidateCategories() throws Exception {
    UUID id = UUID.randomUUID();
    CategoryResponse cat =
        new CategoryResponse(
            id,
            "Nuôi mèo",
            TransactionType.EXPENSE,
            "Danh mục cá nhân",
            "Cat",
            "#FF6B35",
            false,
            false,
            Instant.now());
    when(categoryService.getCategories(userId, TransactionType.EXPENSE, true, null))
        .thenReturn(List.of(cat));
    when(categoryService.createCategory(eq(userId), any())).thenReturn(cat);

    mockMvc
        .perform(get("/api/v1/categories").param("type", "EXPENSE").param("isPopular", "true"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data[0].name").value("Nuôi mèo"));

    mockMvc
        .perform(
            post("/api/v1/categories")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    "{\"name\":\"Nuôi mèo\",\"type\":\"EXPENSE\",\"iconUrl\":\"Cat\",\"colorCode\":\"#FF6B35\"}"))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.httpStatus").value(201));

    mockMvc
        .perform(
            post("/api/v1/categories")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    "{\"name\":\"Bad\",\"type\":\"EXPENSE\",\"iconUrl\":\"Cat\",\"colorCode\":\"not-hex\"}"))
        .andExpect(status().isBadRequest());
  }

  @Test
  @DisplayName(
      "PUT & DELETE /api/v1/categories/{id} return 403 on system category and 409 when in use")
  void shouldReturn403And409OnProtectedCategoryOperations() throws Exception {
    UUID catId = UUID.randomUUID();
    when(categoryService.updateCategory(eq(userId), eq(catId), any()))
        .thenThrow(new BaseAppException(CategoryErrorCode.SYSTEM_CATEGORY_READ_ONLY));
    doThrow(new BaseAppException(CategoryErrorCode.CATEGORY_IN_USE))
        .when(categoryService)
        .deleteCategory(userId, catId);

    mockMvc
        .perform(
            put("/api/v1/categories/{id}", catId)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Đổi\",\"iconUrl\":\"Cat\"}"))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.errorCode").value("CAT_302"));

    mockMvc
        .perform(delete("/api/v1/categories/{id}", catId))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.errorCode").value("CAT_304"));
  }
}
