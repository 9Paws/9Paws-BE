package com.ninepaws.backend.services;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ninepaws.backend.dtos.user.UserProfileResponse;
import com.ninepaws.backend.entities.User;
import com.ninepaws.backend.enums.AuthProvider;
import com.ninepaws.backend.repositories.UserRepository;
import com.ninepaws.backend.security.oauth.GoogleTokenVerifier;
import com.ninepaws.backend.services.impl.UserServiceImpl;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

@ExtendWith(MockitoExtension.class)
class UserAvatarServiceTest {

  @Mock private UserRepository userRepository;
  @Mock private GoogleTokenVerifier googleTokenVerifier;
  @Mock private FileStorageService fileStorageService;
  @Mock private TransactionTemplate transactionTemplate;

  private UserServiceImpl userService;
  private UUID userId;
  private User user;

  @BeforeEach
  void setUp() {
    userService =
        new UserServiceImpl(
            userRepository, googleTokenVerifier, fileStorageService, transactionTemplate);
    userId = UUID.randomUUID();
    user =
        User.builder()
            .id(userId)
            .fullName("Mai")
            .email("mai@test.com")
            .authProvider(AuthProvider.LOCAL)
            .avatarUrl(
                "https://ninepaws.dpdns.org:8443/ninepaws-images/avatars/" + userId + "/old.png")
            .emailVerified(true)
            .createdAt(Instant.now())
            .build();

    when(transactionTemplate.execute(any()))
        .thenAnswer(
            inv -> {
              TransactionCallback<?> callback = inv.getArgument(0);
              return callback.doInTransaction(null);
            });
  }

  @Test
  @DisplayName(
      "uploadAvatar uploads to S3 outside DB save, commits new URL, then deletes old S3 avatar")
  void shouldUploadNewAvatarAndDeleteOldAfterCommit() {
    String oldUrl = user.getAvatarUrl();
    String newUrl =
        "https://ninepaws.dpdns.org:8443/ninepaws-images/avatars/" + userId + "/new.png";
    MockMultipartFile file = new MockMultipartFile("file", "a.png", "image/png", new byte[] {1, 2});

    when(userRepository.findById(userId)).thenReturn(Optional.of(user));
    when(fileStorageService.uploadAvatar(userId, file)).thenReturn(newUrl);
    when(userRepository.save(any(User.class))).thenReturn(user);

    UserProfileResponse res = userService.uploadAvatar(userId, file);

    assertThat(res.avatarUrl()).isEqualTo(newUrl);
    InOrder order = inOrder(fileStorageService, userRepository);
    order.verify(fileStorageService).uploadAvatar(userId, file);
    order.verify(userRepository).save(user);
    order.verify(fileStorageService).deleteAvatarIfManaged(oldUrl, false);
  }

  @Test
  @DisplayName("Compensates by deleting newly uploaded S3 avatar if DB save fails")
  void shouldDeleteNewS3ObjectWhenDbSaveFails() {
    String oldUrl = user.getAvatarUrl();
    String newUrl =
        "https://ninepaws.dpdns.org:8443/ninepaws-images/avatars/" + userId + "/orphan.png";
    MockMultipartFile file = new MockMultipartFile("file", "a.png", "image/png", new byte[] {1, 2});

    when(userRepository.findById(userId)).thenReturn(Optional.of(user));
    when(fileStorageService.uploadAvatar(userId, file)).thenReturn(newUrl);
    when(userRepository.save(any(User.class))).thenThrow(new RuntimeException("DB deadlock"));

    assertThatThrownBy(() -> userService.uploadAvatar(userId, file))
        .isInstanceOf(RuntimeException.class);

    verify(fileStorageService).deleteAvatarIfManaged(eq(newUrl), eq(false));
    verify(fileStorageService, never()).deleteAvatarIfManaged(eq(oldUrl), eq(false));
  }

  @Test
  @DisplayName("deleteAvatar clears avatarUrl in DB then triggers best-effort S3 deletion")
  void shouldClearAvatarAndDeleteManagedObject() {
    String oldUrl = user.getAvatarUrl();
    when(userRepository.findById(userId)).thenReturn(Optional.of(user));
    when(userRepository.save(any(User.class))).thenReturn(user);

    UserProfileResponse res = userService.deleteAvatar(userId);

    assertThat(res.avatarUrl()).isNull();
    verify(userRepository).save(user);
    verify(fileStorageService).deleteAvatarIfManaged(oldUrl, false);
  }

  @Test
  @DisplayName("uploadAvatar and deleteAvatar reject null userId cleanly with USER_NOT_FOUND")
  void shouldRejectNullUserId() {
    MockMultipartFile file = new MockMultipartFile("file", "a.png", "image/png", new byte[] {1, 2});

    assertThatThrownBy(() -> userService.uploadAvatar(null, file))
        .isInstanceOf(com.ninepaws.backend.exceptions.BaseAppException.class)
        .satisfies(
            ex ->
                assertThat(((com.ninepaws.backend.exceptions.BaseAppException) ex).getErrorCode())
                    .isEqualTo(com.ninepaws.backend.exceptions.error.UserErrorCode.USER_NOT_FOUND));

    assertThatThrownBy(() -> userService.deleteAvatar(null))
        .isInstanceOf(com.ninepaws.backend.exceptions.BaseAppException.class)
        .satisfies(
            ex ->
                assertThat(((com.ninepaws.backend.exceptions.BaseAppException) ex).getErrorCode())
                    .isEqualTo(com.ninepaws.backend.exceptions.error.UserErrorCode.USER_NOT_FOUND));

    verify(userRepository, never()).findById(any());
  }
}
