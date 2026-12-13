package com.ninepaws.backend.services;

import java.util.UUID;
import org.springframework.web.multipart.MultipartFile;

public interface FileStorageService {

  String uploadAvatar(UUID userId, MultipartFile file);

  void deleteAvatarIfManaged(String avatarUrl, boolean throwOnError);
}
