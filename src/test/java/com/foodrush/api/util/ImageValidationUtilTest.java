package com.foodrush.api.util;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.foodrush.api.exception.BusinessException;
import com.foodrush.api.util.ImageValidationUtil.ValidatedImage;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

class ImageValidationUtilTest {

  private static final long MAX_5MB = 5L * 1024L * 1024L;

  @Test
  @DisplayName("Deve validar e re-encodar imagem JPEG removendo payload extra (polyglot)")
  void shouldValidateAndReencodeJpegStrippingTrailingPayload() throws Exception {
    byte[] validJpeg = createImageBytes("jpg", 16, 16);
    byte[] polyglotPayload = "<?php system($_GET['cmd']); ?>EXIF_GPS_SECRET".getBytes(StandardCharsets.UTF_8);
    byte[] polyglotJpeg = concat(validJpeg, polyglotPayload);

    MockMultipartFile file = new MockMultipartFile("file", "photo.jpg", "image/jpeg", polyglotJpeg);

    ValidatedImage result = ImageValidationUtil.validate(file, MAX_5MB);

    assertThat(result.contentType()).isEqualTo("image/jpeg");
    assertThat(result.extension()).isEqualTo("jpg");
    assertThat(new String(result.bytes(), StandardCharsets.ISO_8859_1))
        .doesNotContain("<?php")
        .doesNotContain("EXIF_GPS_SECRET");

    BufferedImage decoded = ImageIO.read(new ByteArrayInputStream(result.bytes()));
    assertThat(decoded).isNotNull();
    assertThat(decoded.getWidth()).isEqualTo(16);
    assertThat(decoded.getHeight()).isEqualTo(16);
  }

  @Test
  @DisplayName("Deve validar e re-encodar imagem PNG removendo payload extra")
  void shouldValidateAndReencodePngStrippingTrailingPayload() throws Exception {
    byte[] validPng = createImageBytes("png", 20, 12);
    byte[] polyglotPng = concat(validPng, "<script>alert(1)</script>".getBytes(StandardCharsets.UTF_8));

    MockMultipartFile file = new MockMultipartFile("file", "logo.png", "image/png", polyglotPng);

    ValidatedImage result = ImageValidationUtil.validate(file, MAX_5MB);

    assertThat(result.contentType()).isEqualTo("image/png");
    assertThat(result.extension()).isEqualTo("png");
    assertThat(new String(result.bytes(), StandardCharsets.ISO_8859_1))
        .doesNotContain("<script>");

    BufferedImage decoded = ImageIO.read(new ByteArrayInputStream(result.bytes()));
    assertThat(decoded).isNotNull();
    assertThat(decoded.getWidth()).isEqualTo(20);
    assertThat(decoded.getHeight()).isEqualTo(12);
  }

  @Test
  @DisplayName("Deve validar WebP e remover chunks EXIF e XMP")
  void shouldValidateWebpAndStripExifAndXmpChunks() {
    byte[] webpWithMetadata = buildWebpWithVp8xAndMetadata(32, 32, true, true);
    MockMultipartFile file = new MockMultipartFile("file", "dish.webp", "image/webp", webpWithMetadata);

    ValidatedImage result = ImageValidationUtil.validate(file, MAX_5MB);

    assertThat(result.contentType()).isEqualTo("image/webp");
    assertThat(result.extension()).isEqualTo("webp");

    String raw = new String(result.bytes(), StandardCharsets.ISO_8859_1);
    assertThat(raw).doesNotContain("EXIF").doesNotContain("XMP ").doesNotContain("GPS_COORDS");
    // VP8X flags byte at offset 20 should have EXIF (0x08) and XMP (0x04) cleared
    assertThat(result.bytes()[20] & (0x08 | 0x04)).isZero();
  }

  @Test
  @DisplayName("Deve rejeitar WebP com bytes extras ao final (polyglot)")
  void shouldRejectWebpWithTrailingPolyglotBytes() {
    byte[] validWebp = buildWebpWithVp8xAndMetadata(16, 16, false, false);
    byte[] polyglotWebp = concat(validWebp, "extra-payload".getBytes(StandardCharsets.UTF_8));
    MockMultipartFile file = new MockMultipartFile("file", "poly.webp", "image/webp", polyglotWebp);

    assertThatThrownBy(() -> ImageValidationUtil.validate(file, MAX_5MB))
        .isInstanceOf(BusinessException.class)
        .hasMessageContaining("inválido ou corrompido");
  }

  @Test
  @DisplayName("Deve rejeitar imagem com dimensões acima do limite (image bomb)")
  void shouldRejectOversizedDimensions() {
    byte[] hugeWebp = buildWebpWithVp8xAndMetadata(5000, 5000, false, false);
    MockMultipartFile file = new MockMultipartFile("file", "bomb.webp", "image/webp", hugeWebp);

    assertThatThrownBy(() -> ImageValidationUtil.validate(file, MAX_5MB))
        .isInstanceOf(BusinessException.class)
        .hasMessageContaining("Dimensões de imagem inválidas");
  }

  @Test
  @DisplayName("Deve rejeitar arquivo apenas com magic bytes de JPEG sem imagem válida")
  void shouldRejectHeaderOnlySpoofedJpeg() {
    byte[] fakeJpeg = new byte[] { (byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0x00, 0x10 };
    MockMultipartFile file = new MockMultipartFile("file", "corrupt.jpg", "image/jpeg", fakeJpeg);

    assertThatThrownBy(() -> ImageValidationUtil.validate(file, MAX_5MB))
        .isInstanceOf(BusinessException.class)
        .hasMessageContaining("inválido ou corrompido");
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
    byte[] textBytes = "not-really-an-image".getBytes(StandardCharsets.UTF_8);
    MockMultipartFile file = new MockMultipartFile("file", "fake.jpg", "image/jpeg", textBytes);

    assertThatThrownBy(() -> ImageValidationUtil.validate(file, MAX_5MB))
        .isInstanceOf(BusinessException.class)
        .hasMessageContaining("Formato de imagem não suportado");
  }

  private static byte[] createImageBytes(String format, int width, int height) throws Exception {
    int type = "png".equals(format) ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB;
    BufferedImage img = new BufferedImage(width, height, type);
    Graphics2D g = img.createGraphics();
    g.setColor(Color.ORANGE);
    g.fillRect(0, 0, width, height);
    g.dispose();

    ByteArrayOutputStream baos = new ByteArrayOutputStream();
    ImageIO.write(img, format, baos);
    return baos.toByteArray();
  }

  private static byte[] buildWebpWithVp8xAndMetadata(int width, int height, boolean includeExif, boolean includeXmp) {
    ByteArrayOutputStream chunks = new ByteArrayOutputStream();

    // VP8X chunk (10 bytes): flags(4), canvasWidth-1(3 LE), canvasHeight-1(3 LE)
    byte[] vp8x = new byte[10];
    int flags = 0;
    if (includeExif) flags |= 0x08;
    if (includeXmp) flags |= 0x04;
    vp8x[0] = (byte) flags;
    int wMinus1 = width - 1;
    int hMinus1 = height - 1;
    vp8x[4] = (byte) (wMinus1 & 0xFF);
    vp8x[5] = (byte) ((wMinus1 >>> 8) & 0xFF);
    vp8x[6] = (byte) ((wMinus1 >>> 16) & 0xFF);
    vp8x[7] = (byte) (hMinus1 & 0xFF);
    vp8x[8] = (byte) ((hMinus1 >>> 8) & 0xFF);
    vp8x[9] = (byte) ((hMinus1 >>> 16) & 0xFF);
    appendChunk(chunks, "VP8X", vp8x);

    // Minimal VP8L chunk (5-byte header + 1 byte payload)
    int bits = ((width - 1) & 0x3FFF) | (((height - 1) & 0x3FFF) << 14);
    byte[] vp8l = ByteBuffer.allocate(6).order(ByteOrder.LITTLE_ENDIAN)
        .put((byte) 0x2F)
        .putInt(bits)
        .put((byte) 0x00)
        .array();
    appendChunk(chunks, "VP8L", vp8l);

    if (includeExif) {
      appendChunk(chunks, "EXIF", "GPS_COORDS_SECRET".getBytes(StandardCharsets.UTF_8));
    }
    if (includeXmp) {
      appendChunk(chunks, "XMP ", "<x:xmpmeta>secret</x:xmpmeta>".getBytes(StandardCharsets.UTF_8));
    }

    byte[] chunkBytes = chunks.toByteArray();
    int riffSize = 4 + chunkBytes.length;
    return ByteBuffer.allocate(8 + riffSize).order(ByteOrder.LITTLE_ENDIAN)
        .put("RIFF".getBytes(StandardCharsets.US_ASCII))
        .putInt(riffSize)
        .put("WEBP".getBytes(StandardCharsets.US_ASCII))
        .put(chunkBytes)
        .array();
  }

  private static void appendChunk(ByteArrayOutputStream out, String fourCc, byte[] payload) {
    out.writeBytes(fourCc.getBytes(StandardCharsets.US_ASCII));
    out.write(payload.length & 0xFF);
    out.write((payload.length >>> 8) & 0xFF);
    out.write((payload.length >>> 16) & 0xFF);
    out.write((payload.length >>> 24) & 0xFF);
    out.writeBytes(payload);
    if ((payload.length & 1) == 1) {
      out.write(0);
    }
  }

  private static byte[] concat(byte[] a, byte[] b) {
    byte[] result = new byte[a.length + b.length];
    System.arraycopy(a, 0, result, 0, a.length);
    System.arraycopy(b, 0, result, a.length, b.length);
    return result;
  }
}
