package com.foodrush.api.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "storage.s3")
public record StorageProperties(
    String endpoint,
    String region,
    String bucket,
    String accessKeyId,
    String secretAccessKey,
    Boolean pathStyleAccess,
    Boolean autoCreateBucket,
    Long presignedUrlExpirationMinutes,
    Long maxFileSizeBytes
) {
  public static final String DEFAULT_REGION = "auto";
  public static final long DEFAULT_PRESIGNED_EXPIRATION_MINUTES = 60L;
  public static final long DEFAULT_MAX_FILE_SIZE_BYTES = 5L * 1024L * 1024L;

  public StorageProperties {
    if (region == null || region.isBlank()) {
      region = DEFAULT_REGION;
    }
    if (pathStyleAccess == null) {
      pathStyleAccess = true;
    }
    if (autoCreateBucket == null) {
      autoCreateBucket = false;
    }
    if (presignedUrlExpirationMinutes == null || presignedUrlExpirationMinutes <= 0) {
      presignedUrlExpirationMinutes = DEFAULT_PRESIGNED_EXPIRATION_MINUTES;
    }
    if (maxFileSizeBytes == null || maxFileSizeBytes <= 0) {
      maxFileSizeBytes = DEFAULT_MAX_FILE_SIZE_BYTES;
    }
  }

  public boolean isConfigured() {
    return bucket != null && !bucket.isBlank()
        && accessKeyId != null && !accessKeyId.isBlank()
        && secretAccessKey != null && !secretAccessKey.isBlank();
  }
}
