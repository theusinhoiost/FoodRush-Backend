package com.foodrush.api.service;

import com.foodrush.api.exception.BusinessException;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.multipart.MultipartFile;

@Slf4j
public class NoOpStorageService implements StorageService {

  @Override
  public String uploadImage(String folder, UUID ownerId, MultipartFile file) {
    throw new BusinessException(
        "Armazenamento de imagens (S3/Railway Bucket) não está configurado neste ambiente."
    );
  }

  @Override
  public void delete(String key) {
    if (key != null && !key.isBlank()) {
      log.debug("Storage not configured; skipping deletion of key '{}'", key);
    }
  }

  @Override
  public String generatePresignedUrl(String key) {
    if (key != null && (key.startsWith("http://") || key.startsWith("https://"))) {
      return key;
    }
    return null;
  }
}
