package com.foodrush.api.util;

import com.foodrush.api.exception.BusinessException;
import java.io.IOException;
import org.springframework.web.multipart.MultipartFile;

public final class ImageValidationUtil {

  public record ValidatedImage(byte[] bytes, String contentType, String extension) {}

  private ImageValidationUtil() {}

  public static ValidatedImage validate(MultipartFile file, long maxFileSizeBytes) {
    if (file == null || file.isEmpty()) {
      throw new BusinessException("O arquivo de imagem é obrigatório e não pode estar vazio.");
    }

    if (file.getSize() > maxFileSizeBytes) {
      long maxMb = Math.max(1L, maxFileSizeBytes / (1024L * 1024L));
      throw new BusinessException(
          "A imagem excede o tamanho máximo permitido de " + maxMb + " MB."
      );
    }

    byte[] bytes;
    try {
      bytes = file.getBytes();
    } catch (IOException e) {
      throw new BusinessException("Não foi possível ler o arquivo de imagem enviado.");
    }

    if (bytes.length > maxFileSizeBytes) {
      long maxMb = Math.max(1L, maxFileSizeBytes / (1024L * 1024L));
      throw new BusinessException(
          "A imagem excede o tamanho máximo permitido de " + maxMb + " MB."
      );
    }

    if (isJpeg(bytes)) {
      return new ValidatedImage(bytes, "image/jpeg", "jpg");
    }
    if (isPng(bytes)) {
      return new ValidatedImage(bytes, "image/png", "png");
    }
    if (isWebp(bytes)) {
      return new ValidatedImage(bytes, "image/webp", "webp");
    }

    throw new BusinessException(
        "Formato de imagem não suportado. Envie um arquivo JPEG, PNG ou WebP válido."
    );
  }

  private static boolean isJpeg(byte[] bytes) {
    return bytes.length >= 3
        && (bytes[0] & 0xFF) == 0xFF
        && (bytes[1] & 0xFF) == 0xD8
        && (bytes[2] & 0xFF) == 0xFF;
  }

  private static boolean isPng(byte[] bytes) {
    return bytes.length >= 8
        && (bytes[0] & 0xFF) == 0x89
        && bytes[1] == 0x50
        && bytes[2] == 0x4E
        && bytes[3] == 0x47
        && bytes[4] == 0x0D
        && bytes[5] == 0x0A
        && bytes[6] == 0x1A
        && bytes[7] == 0x0A;
  }

  private static boolean isWebp(byte[] bytes) {
    return bytes.length >= 12
        && bytes[0] == 'R' && bytes[1] == 'I' && bytes[2] == 'F' && bytes[3] == 'F'
        && bytes[8] == 'W' && bytes[9] == 'E' && bytes[10] == 'B' && bytes[11] == 'P';
  }
}
