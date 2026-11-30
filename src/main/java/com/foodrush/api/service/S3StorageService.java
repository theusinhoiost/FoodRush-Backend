package com.foodrush.api.service;

import com.foodrush.api.config.StorageProperties;
import com.foodrush.api.exception.BusinessException;
import com.foodrush.api.util.ImageValidationUtil;
import com.foodrush.api.util.ImageValidationUtil.ValidatedImage;
import java.time.Duration;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.multipart.MultipartFile;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.CreateBucketRequest;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.HeadBucketRequest;
import software.amazon.awssdk.services.s3.model.NoSuchBucketException;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.S3Exception;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.GetObjectPresignRequest;

@Slf4j
@RequiredArgsConstructor
public class S3StorageService implements StorageService {

  private final S3Client s3Client;
  private final S3Presigner s3Presigner;
  private final StorageProperties properties;
  private volatile boolean bucketVerified = false;

  @Override
  public String uploadImage(String folder, UUID ownerId, MultipartFile file) {
    ValidatedImage validated = ImageValidationUtil.validate(file, properties.maxFileSizeBytes());
    ensureBucketExistsIfEnabled();
    String key = String.format("%s/%s/%s.%s", folder, ownerId, UUID.randomUUID(), validated.extension());

    try {
      PutObjectRequest putRequest = PutObjectRequest.builder()
          .bucket(properties.bucket())
          .key(key)
          .contentType(validated.contentType())
          .contentLength((long) validated.bytes().length)
          .cacheControl("public, max-age=31536000, immutable")
          .build();

      s3Client.putObject(putRequest, RequestBody.fromBytes(validated.bytes()));
      log.debug("Uploaded image to S3 bucket '{}' with key '{}'", properties.bucket(), key);
      return key;
    } catch (Exception e) {
      log.error("Failed to upload image to S3 bucket '{}' with key '{}'", properties.bucket(), key, e);
      throw new BusinessException("Erro ao enviar imagem para o armazenamento. Tente novamente.");
    }
  }

  @Override
  public void delete(String key) {
    if (key == null || key.isBlank() || isExternalUrl(key)) {
      return;
    }

    try {
      DeleteObjectRequest deleteRequest = DeleteObjectRequest.builder()
          .bucket(properties.bucket())
          .key(key)
          .build();

      s3Client.deleteObject(deleteRequest);
      log.debug("Deleted object '{}' from S3 bucket '{}'", key, properties.bucket());
    } catch (Exception e) {
      log.warn("Failed to delete old object '{}' from S3 bucket '{}': {}", key, properties.bucket(), e.getMessage());
    }
  }

  @Override
  public String generatePresignedUrl(String key) {
    if (key == null || key.isBlank()) {
      return null;
    }
    if (isExternalUrl(key)) {
      return key;
    }

    try {
      GetObjectRequest getObjectRequest = GetObjectRequest.builder()
          .bucket(properties.bucket())
          .key(key)
          .build();

      GetObjectPresignRequest presignRequest = GetObjectPresignRequest.builder()
          .signatureDuration(Duration.ofMinutes(properties.presignedUrlExpirationMinutes()))
          .getObjectRequest(getObjectRequest)
          .build();

      return s3Presigner.presignGetObject(presignRequest).url().toString();
    } catch (Exception e) {
      log.warn("Failed to generate presigned URL for key '{}': {}", key, e.getMessage());
      return null;
    }
  }

  private void ensureBucketExistsIfEnabled() {
    if (!Boolean.TRUE.equals(properties.autoCreateBucket()) || bucketVerified) {
      return;
    }

    try {
      s3Client.headBucket(HeadBucketRequest.builder().bucket(properties.bucket()).build());
      bucketVerified = true;
    } catch (NoSuchBucketException e) {
      createBucket();
    } catch (S3Exception e) {
      if (e.statusCode() == 404) {
        createBucket();
      } else {
        throw e;
      }
    }
  }

  private void createBucket() {
    s3Client.createBucket(CreateBucketRequest.builder().bucket(properties.bucket()).build());
    bucketVerified = true;
    log.info("Auto-created local S3 bucket '{}'", properties.bucket());
  }

  private boolean isExternalUrl(String key) {
    return key.startsWith("http://") || key.startsWith("https://");
  }
}
