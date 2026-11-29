package com.foodrush.api.util;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.foodrush.api.exception.BusinessException;
import com.foodrush.api.util.ImageValidationUtil.ValidatedImage;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

class ImageValidationUtilTest {

  private static final long MAX_5MB = 5L * 1024L * 1024L;

  @Test
  @DisplayName("Deve validar imagem JPEG pelos magic bytes")
  void shouldValidateJpegByMagicBytes() {
    byte[] jpegBytes = new byte[] { (byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0x00, 0x10 };
    MockMultipartFile file = new MockMultipartFile("file", "photo.jpg", "image/jpeg", jpegBytes);

    ValidatedImage result = ImageValidationUtil.validate(file, MAX_5MB);

    assertThat(result.contentType()).isEqualTo("image/jpeg");
    assertThat(result.extension()).isEqualTo("jpg");
    assertThat(result.bytes()).isEqualTo(jpegBytes);
  }

  @Test
  @DisplayName("Deve validar imagem PNG pelos magic bytes")
  void shouldValidatePngByMagicBytes() {
    byte[] pngBytes = new byte[] { (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0x00 };
    MockMultipartFile file = new MockMultipartFile("file", "logo.png", "image/png", pngBytes);

    ValidatedImage result = ImageValidationUtil.validate(file, MAX_5MB);

    assertThat(result.contentType()).isEqualTo("image/png");
    assertThat(result.extension()).isEqualTo("png");
  }

  @Test
  @DisplayName("Deve validar imagem WebP pelos magic bytes")
  void shouldValidateWebpByMagicBytes() {
    byte[] webpBytes = new byte[] {
        'R', 'I', 'F', 'F', 0x00, 0x00, 0x00, 0x00, 'W', 'E', 'B', 'P', 0x56, 0x50
    };
    MockMultipartFile file = new MockMultipartFile("file", "dish.webp", "image/webp", webpBytes);

    ValidatedImage result = ImageValidationUtil.validate(file, MAX_5MB);

    assertThat(result.contentType()).isEqualTo("image/webp");
    assertThat(result.extension()).isEqualTo("webp");
  }

  @Test
  @DisplayName("Deve rejeitar arquivo vazio")
  void shouldRejectEmptyFile() {
    MockMultipartFile empty = new MockMultipartFile("file", "empty.jpg", "image/jpeg", new byte[0]);

    assertThatThrownBy(() -> ImageValidationUtil.validate(empty, MAX_5MB))
        .isInstanceOf(BusinessException.class)
        .hasMessageContaining("obrigatório");
  }

  @Test
  @DisplayName("Deve rejeitar arquivo acima do tamanho máximo")
  void shouldRejectOversizedFile() {
    byte[] bigBytes = new byte[20];
    bigBytes[0] = (byte) 0xFF;
    bigBytes[1] = (byte) 0xD8;
    bigBytes[2] = (byte) 0xFF;
    MockMultipartFile file = new MockMultipartFile("file", "big.jpg", "image/jpeg", bigBytes);

    assertThatThrownBy(() -> ImageValidationUtil.validate(file, 10L))
        .isInstanceOf(BusinessException.class)
        .hasMessageContaining("tamanho máximo");
  }

  @Test
  @DisplayName("Deve rejeitar arquivo com conteúdo inválido mesmo com extensão .jpg")
  void shouldRejectSpoofedImageExtension() {
    byte[] textBytes = "not-really-an-image".getBytes();
    MockMultipartFile file = new MockMultipartFile("file", "fake.jpg", "image/jpeg", textBytes);

    assertThatThrownBy(() -> ImageValidationUtil.validate(file, MAX_5MB))
        .isInstanceOf(BusinessException.class)
        .hasMessageContaining("Formato de imagem não suportado");
  }
}
