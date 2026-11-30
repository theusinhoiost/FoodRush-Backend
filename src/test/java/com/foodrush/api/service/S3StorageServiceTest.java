package com.foodrush.api.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.foodrush.api.config.StorageProperties;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.util.UUID;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectResponse;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.GetObjectPresignRequest;
import software.amazon.awssdk.services.s3.presigner.model.PresignedGetObjectRequest;

@ExtendWith(MockitoExtension.class)
class S3StorageServiceTest {

  @Mock
  private S3Client s3Client;

  @Mock
  private S3Presigner s3Presigner;

  private S3StorageService storageService;

  @BeforeEach
  void setUp() {
    StorageProperties properties = new StorageProperties(
        "https://storage.railway.app",
        "auto",
        "foodrush-images",
        "access-key",
        "secret-key",
        true,
        false,
        60L,
        5L * 1024L * 1024L
    );
    storageService = new S3StorageService(s3Client, s3Presigner, properties);
  }

  @Test
  @DisplayName("Deve fazer upload de imagem válida e retornar a key gerada")
  void shouldUploadValidImageAndReturnKey() throws Exception {
    UUID ownerId = UUID.randomUUID();
    ByteArrayOutputStream baos = new ByteArrayOutputStream();
    ImageIO.write(new BufferedImage(8, 8, BufferedImage.TYPE_INT_ARGB), "png", baos);
    MockMultipartFile file = new MockMultipartFile("file", "logo.png", "image/png", baos.toByteArray());

    when(s3Client.putObject(any(PutObjectRequest.class), any(RequestBody.class)))
        .thenReturn(PutObjectResponse.builder().build());

    String key = storageService.uploadImage("restaurants", ownerId, file);

    assertThat(key).startsWith("restaurants/" + ownerId + "/").endsWith(".png");

    ArgumentCaptor<PutObjectRequest> captor = ArgumentCaptor.forClass(PutObjectRequest.class);
    verify(s3Client).putObject(captor.capture(), any(RequestBody.class));
    assertThat(captor.getValue().bucket()).isEqualTo("foodrush-images");
    assertThat(captor.getValue().key()).isEqualTo(key);
    assertThat(captor.getValue().contentType()).isEqualTo("image/png");
  }

  @Test
  @DisplayName("Deve gerar presigned GET URL para key válida")
  void shouldGeneratePresignedUrl() throws Exception {
    String key = "menu-items/123/dish.webp";
    PresignedGetObjectRequest presigned = mock(PresignedGetObjectRequest.class);
    when(presigned.url()).thenReturn(URI.create("https://storage.railway.app/foodrush-images/" + key + "?sig=abc").toURL());
    when(s3Presigner.presignGetObject(any(GetObjectPresignRequest.class))).thenReturn(presigned);

    String url = storageService.generatePresignedUrl(key);

    assertThat(url).contains(key).contains("sig=abc");
  }

  @Test
  @DisplayName("Deve retornar null ao gerar presigned URL para key nula ou vazia")
  void shouldReturnNullForBlankKey() {
    assertThat(storageService.generatePresignedUrl(null)).isNull();
    assertThat(storageService.generatePresignedUrl("   ")).isNull();
    verify(s3Presigner, never()).presignGetObject(any(GetObjectPresignRequest.class));
  }

  @Test
  @DisplayName("Deve deletar objeto no S3 e ignorar erro de deleção sem lançar exceção")
  void shouldDeleteObjectBestEffort() {
    doThrow(new RuntimeException("S3 temporary error"))
        .when(s3Client)
        .deleteObject(any(DeleteObjectRequest.class));

    storageService.delete("users/123/old.jpg");

    verify(s3Client).deleteObject(any(DeleteObjectRequest.class));
  }

  @Test
  @DisplayName("Deve retornar URL externa mockada diretamente sem assinar no S3 e ignorar deleção no S3")
  void shouldPassThroughExternalMockUrls() {
    String mockUrl = "https://images.unsplash.com/photo-1568901346375-23c9450c58cd";

    assertThat(storageService.generatePresignedUrl(mockUrl)).isEqualTo(mockUrl);
    verify(s3Presigner, never()).presignGetObject(any(GetObjectPresignRequest.class));

    storageService.delete(mockUrl);
    verify(s3Client, never()).deleteObject(any(DeleteObjectRequest.class));
  }
}
