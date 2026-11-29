package com.foodrush.api.service;

import java.util.UUID;
import org.springframework.web.multipart.MultipartFile;

public interface StorageService {

  /**
   * Validates and uploads an image to object storage, returning the stored object key.
   */
  String uploadImage(String folder, UUID ownerId, MultipartFile file);

  /**
   * Deletes an object by its key (best-effort).
   */
  void delete(String key);

  /**
   * Generates a temporary presigned GET URL for a stored object key, or null if key is blank.
   */
  String generatePresignedUrl(String key);
}
