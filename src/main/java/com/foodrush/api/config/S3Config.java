package com.foodrush.api.config;

import com.foodrush.api.service.NoOpStorageService;
import com.foodrush.api.service.S3StorageService;
import com.foodrush.api.service.StorageService;
import java.net.URI;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3ClientBuilder;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

@Configuration
@EnableConfigurationProperties(StorageProperties.class)
public class S3Config {

  @Bean(destroyMethod = "close")
  @ConditionalOnExpression(
      "!'${storage.s3.bucket:}'.isBlank() && !'${storage.s3.access-key-id:}'.isBlank() && !'${storage.s3.secret-access-key:}'.isBlank()"
  )
  public S3Client s3Client(StorageProperties properties) {
    StaticCredentialsProvider credentialsProvider = StaticCredentialsProvider.create(
        AwsBasicCredentials.create(properties.accessKeyId(), properties.secretAccessKey())
    );

    S3Configuration s3Configuration = S3Configuration.builder()
        .pathStyleAccessEnabled(Boolean.TRUE.equals(properties.pathStyleAccess()))
        .build();

    S3ClientBuilder builder = S3Client.builder()
        .credentialsProvider(credentialsProvider)
        .region(Region.of(properties.region()))
        .serviceConfiguration(s3Configuration);

    if (properties.endpoint() != null && !properties.endpoint().isBlank()) {
      builder.endpointOverride(URI.create(properties.endpoint()));
    }

    return builder.build();
  }

  @Bean(destroyMethod = "close")
  @ConditionalOnExpression(
      "!'${storage.s3.bucket:}'.isBlank() && !'${storage.s3.access-key-id:}'.isBlank() && !'${storage.s3.secret-access-key:}'.isBlank()"
  )
  public S3Presigner s3Presigner(StorageProperties properties) {
    StaticCredentialsProvider credentialsProvider = StaticCredentialsProvider.create(
        AwsBasicCredentials.create(properties.accessKeyId(), properties.secretAccessKey())
    );

    S3Configuration s3Configuration = S3Configuration.builder()
        .pathStyleAccessEnabled(Boolean.TRUE.equals(properties.pathStyleAccess()))
        .build();

    S3Presigner.Builder builder = S3Presigner.builder()
        .credentialsProvider(credentialsProvider)
        .region(Region.of(properties.region()))
        .serviceConfiguration(s3Configuration);

    if (properties.endpoint() != null && !properties.endpoint().isBlank()) {
      builder.endpointOverride(URI.create(properties.endpoint()));
    }

    return builder.build();
  }

  @Bean
  public StorageService storageService(
      ObjectProvider<S3Client> s3ClientProvider,
      ObjectProvider<S3Presigner> s3PresignerProvider,
      StorageProperties properties
  ) {
    S3Client s3Client = s3ClientProvider.getIfAvailable();
    S3Presigner s3Presigner = s3PresignerProvider.getIfAvailable();
    if (s3Client != null && s3Presigner != null) {
      return new S3StorageService(s3Client, s3Presigner, properties);
    }
    return new NoOpStorageService();
  }
}
