package com.ninepaws.backend.controllers;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ninepaws.backend.dtos.user.UserProfileResponse;
import com.ninepaws.backend.dtos.user.UserSettingsDto;
import com.ninepaws.backend.enums.AuthProvider;
import com.ninepaws.backend.exceptions.BaseAppException;
import com.ninepaws.backend.exceptions.GlobalExceptionHandler;
import com.ninepaws.backend.exceptions.error.StorageErrorCode;
import com.ninepaws.backend.security.UserPrincipal;
import com.ninepaws.backend.services.UserService;
import java.time.Instant;
import java.util.Collections;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

@ExtendWith(MockitoExtension.class)
class UserAvatarControllerTest {

  @Mock private UserService userService;
  @InjectMocks private UserController userController;

  private MockMvc mockMvc;
  private UUID userId;

  @BeforeEach
  void setUp() {
    mockMvc =
        MockMvcBuilders.standaloneSetup(userController)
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
  @DisplayName(
      "Supports POST & DELETE /api/v1/users/me/avatar and maps missing part (WEB_400) + storage errors")
  void shouldSupportAvatarEndpoints() throws Exception {
    UserProfileResponse uploaded =
        new UserProfileResponse(
            userId,
            "Mai",
            "mai@test.com",
            null,
            "https://ninepaws.dpdns.org:8443/ninepaws-images/avatars/u.png",
            AuthProvider.LOCAL,
            false,
            true,
            10,
            new UserSettingsDto(false, true, "21:00", "VND", "vi"),
            Instant.now());
    UserProfileResponse cleared =
        new UserProfileResponse(
            userId,
            "Mai",
            "mai@test.com",
            null,
            null,
            AuthProvider.LOCAL,
            false,
            true,
            10,
            new UserSettingsDto(false, true, "21:00", "VND", "vi"),
            Instant.now());

    MockMultipartFile validFile =
        new MockMultipartFile("file", "avatar.png", "image/png", new byte[] {1, 2, 3});
    when(userService.uploadAvatar(eq(userId), any())).thenReturn(uploaded);
    when(userService.deleteAvatar(userId)).thenReturn(cleared);

    mockMvc
        .perform(multipart("/api/v1/users/me/avatar").file(validFile))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.httpStatus").value(200))
        .andExpect(
            jsonPath("$.data.avatarUrl")
                .value("https://ninepaws.dpdns.org:8443/ninepaws-images/avatars/u.png"));

    mockMvc
        .perform(delete("/api/v1/users/me/avatar"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.httpStatus").value(200))
        .andExpect(jsonPath("$.data.avatarUrl").isEmpty());

    // Missing multipart "file" -> 400 WEB_400
    mockMvc
        .perform(multipart("/api/v1/users/me/avatar"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.errorCode").value("WEB_400"));

    when(userService.uploadAvatar(eq(userId), any()))
        .thenThrow(new BaseAppException(StorageErrorCode.FILE_TYPE_NOT_ALLOWED));
    mockMvc
        .perform(multipart("/api/v1/users/me/avatar").file(validFile))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.errorCode").value("FILE_902"));

    when(userService.uploadAvatar(eq(userId), any()))
        .thenThrow(new BaseAppException(StorageErrorCode.FILE_STORAGE_UNAVAILABLE));
    mockMvc
        .perform(multipart("/api/v1/users/me/avatar").file(validFile))
        .andExpect(status().isServiceUnavailable())
        .andExpect(jsonPath("$.errorCode").value("FILE_904"));
  }
}
