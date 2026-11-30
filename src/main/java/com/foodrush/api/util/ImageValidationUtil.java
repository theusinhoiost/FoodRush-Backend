package com.foodrush.api.util;

import com.foodrush.api.exception.BusinessException;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.Iterator;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import org.springframework.web.multipart.MultipartFile;

public final class ImageValidationUtil {

  public static final int MAX_IMAGE_WIDTH = 4096;
  public static final int MAX_IMAGE_HEIGHT = 4096;
  public static final long MAX_IMAGE_PIXELS = 16_777_216L; // 16 MP

  public record ValidatedImage(byte[] bytes, String contentType, String extension) {}

  private ImageValidationUtil() {}

  public static ValidatedImage validate(MultipartFile file, long maxFileSizeBytes) {
    if (file == null || file.isEmpty()) {
      throw new BusinessException("O arquivo de imagem é obrigatório e não pode estar vazio.");
    }

    if (file.getSize() > maxFileSizeBytes) {
      throw oversizedException(maxFileSizeBytes);
    }

    byte[] bytes;
    try {
      bytes = file.getBytes();
    } catch (IOException e) {
      throw new BusinessException("Não foi possível ler o arquivo de imagem enviado.");
    }

    if (bytes.length > maxFileSizeBytes) {
      throw oversizedException(maxFileSizeBytes);
    }

    ValidatedImage sanitized;
    if (isJpeg(bytes)) {
      byte[] cleanJpeg = reencodeWithImageIo(bytes, "jpg", false);
      sanitized = new ValidatedImage(cleanJpeg, "image/jpeg", "jpg");
    } else if (isPng(bytes)) {
      byte[] cleanPng = reencodeWithImageIo(bytes, "png", true);
      sanitized = new ValidatedImage(cleanPng, "image/png", "png");
    } else if (isWebp(bytes)) {
      byte[] cleanWebp = sanitizeWebp(bytes);
      sanitized = new ValidatedImage(cleanWebp, "image/webp", "webp");
    } else {
      throw new BusinessException(
          "Formato de imagem não suportado. Envie um arquivo JPEG, PNG ou WebP válido."
      );
    }

    if (sanitized.bytes().length > maxFileSizeBytes) {
      throw oversizedException(maxFileSizeBytes);
    }

    return sanitized;
  }

  private static BusinessException oversizedException(long maxFileSizeBytes) {
    long maxMb = Math.max(1L, maxFileSizeBytes / (1024L * 1024L));
    return new BusinessException(
        "A imagem excede o tamanho máximo permitido de " + maxMb + " MB."
    );
  }

  private static byte[] reencodeWithImageIo(byte[] inputBytes, String formatName, boolean preserveAlpha) {
    try (ImageInputStream iis = ImageIO.createImageInputStream(new ByteArrayInputStream(inputBytes))) {
      if (iis == null) {
        throw invalidImageContentException();
      }

      Iterator<ImageReader> readers = ImageIO.getImageReaders(iis);
      if (!readers.hasNext()) {
        throw invalidImageContentException();
      }

      ImageReader reader = readers.next();
      try {
        reader.setInput(iis, true, true);
        int width = reader.getWidth(0);
        int height = reader.getHeight(0);
        validateDimensions(width, height);

        BufferedImage decoded = reader.read(0);
        if (decoded == null) {
          throw invalidImageContentException();
        }

        int targetType = preserveAlpha ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB;
        BufferedImage cleanImage = new BufferedImage(width, height, targetType);
        Graphics2D graphics = cleanImage.createGraphics();
        try {
          if (!preserveAlpha) {
            graphics.setColor(Color.WHITE);
            graphics.fillRect(0, 0, width, height);
          }
          graphics.drawImage(decoded, 0, 0, null);
        } finally {
          graphics.dispose();
        }

        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        boolean written = ImageIO.write(cleanImage, formatName, baos);
        if (!written || baos.size() == 0) {
          throw new BusinessException("Não foi possível processar a imagem enviada.");
        }
        return baos.toByteArray();
      } finally {
        reader.dispose();
      }
    } catch (BusinessException e) {
      throw e;
    } catch (Exception e) {
      throw invalidImageContentException();
    }
  }

  /**
   * Validates WebP RIFF container integrity (rejecting trailing polyglot data and oversized dimensions)
   * and strips EXIF/XMP metadata chunks while preserving image and animation payloads.
   */
  private static byte[] sanitizeWebp(byte[] bytes) {
    if (bytes.length < 20) {
      throw invalidImageContentException();
    }

    long riffDeclaredSize = readUint32LE(bytes, 4);
    if (riffDeclaredSize < 12 || riffDeclaredSize + 8L != bytes.length) {
      throw invalidImageContentException();
    }

    ByteArrayOutputStream chunksOut = new ByteArrayOutputStream();
    boolean hasImageChunk = false;
    boolean dimensionsValidated = false;
    int offset = 12;

    while (offset < bytes.length) {
      if (offset + 8 > bytes.length) {
        throw invalidImageContentException();
      }

      String fourCc = new String(bytes, offset, 4, StandardCharsets.US_ASCII);
      long chunkSizeLong = readUint32LE(bytes, offset + 4);
      long paddedSizeLong = chunkSizeLong + (chunkSizeLong % 2L);
      if (chunkSizeLong > Integer.MAX_VALUE || offset + 8L + paddedSizeLong > bytes.length) {
        throw invalidImageContentException();
      }

      int chunkSize = (int) chunkSizeLong;
      int payloadStart = offset + 8;

      if ("EXIF".equals(fourCc) || "XMP ".equals(fourCc)) {
        // Strip EXIF and XMP metadata chunks
        offset += 8 + (int) paddedSizeLong;
        continue;
      }

      if ("VP8X".equals(fourCc)) {
        if (chunkSize < 10) {
          throw invalidImageContentException();
        }
        int width = 1 + readUint24LE(bytes, payloadStart + 4);
        int height = 1 + readUint24LE(bytes, payloadStart + 7);
        validateDimensions(width, height);
        dimensionsValidated = true;

        byte[] vp8xPayload = new byte[chunkSize];
        System.arraycopy(bytes, payloadStart, vp8xPayload, 0, chunkSize);
        // Clear EXIF (bit 3 = 0x08) and XMP (bit 2 = 0x04) metadata flags
        vp8xPayload[0] = (byte) (vp8xPayload[0] & ~(0x08 | 0x04));
        writeChunk(chunksOut, fourCc, vp8xPayload);
      } else if ("VP8 ".equals(fourCc)) {
        hasImageChunk = true;
        if (!dimensionsValidated) {
          if (chunkSize < 10
              || (bytes[payloadStart + 3] & 0xFF) != 0x9D
              || (bytes[payloadStart + 4] & 0xFF) != 0x01
              || (bytes[payloadStart + 5] & 0xFF) != 0x2A) {
            throw invalidImageContentException();
          }
          int width = readUint16LE(bytes, payloadStart + 6) & 0x3FFF;
          int height = readUint16LE(bytes, payloadStart + 8) & 0x3FFF;
          validateDimensions(width, height);
          dimensionsValidated = true;
        }
        writeChunk(chunksOut, fourCc, bytes, payloadStart, chunkSize);
      } else if ("VP8L".equals(fourCc)) {
        hasImageChunk = true;
        if (!dimensionsValidated) {
          if (chunkSize < 5 || (bytes[payloadStart] & 0xFF) != 0x2F) {
            throw invalidImageContentException();
          }
          int bits = (int) readUint32LE(bytes, payloadStart + 1);
          int width = 1 + (bits & 0x3FFF);
          int height = 1 + ((bits >>> 14) & 0x3FFF);
          validateDimensions(width, height);
          dimensionsValidated = true;
        }
        writeChunk(chunksOut, fourCc, bytes, payloadStart, chunkSize);
      } else if ("ANMF".equals(fourCc)) {
        hasImageChunk = true;
        writeChunk(chunksOut, fourCc, bytes, payloadStart, chunkSize);
      } else if ("ALPH".equals(fourCc) || "ANIM".equals(fourCc) || "ICCP".equals(fourCc)) {
        writeChunk(chunksOut, fourCc, bytes, payloadStart, chunkSize);
      } else {
        // Reject unknown/unexpected RIFF chunks to prevent hidden payloads
        throw invalidImageContentException();
      }

      offset += 8 + (int) paddedSizeLong;
    }

    if (!hasImageChunk || !dimensionsValidated) {
      throw invalidImageContentException();
    }

    byte[] sanitizedChunks = chunksOut.toByteArray();
    int totalRiffSize = 4 + sanitizedChunks.length;
    ByteBuffer out = ByteBuffer.allocate(8 + totalRiffSize).order(ByteOrder.LITTLE_ENDIAN);
    out.put("RIFF".getBytes(StandardCharsets.US_ASCII));
    out.putInt(totalRiffSize);
    out.put("WEBP".getBytes(StandardCharsets.US_ASCII));
    out.put(sanitizedChunks);
    return out.array();
  }

  private static void validateDimensions(int width, int height) {
    if (width <= 0 || height <= 0
        || width > MAX_IMAGE_WIDTH
        || height > MAX_IMAGE_HEIGHT
        || (long) width * (long) height > MAX_IMAGE_PIXELS) {
      throw new BusinessException(
          "Dimensões de imagem inválidas. O tamanho máximo permitido é "
              + MAX_IMAGE_WIDTH + "x" + MAX_IMAGE_HEIGHT + " pixels."
      );
    }
  }

  private static BusinessException invalidImageContentException() {
    return new BusinessException(
        "Arquivo de imagem inválido ou corrompido. Envie um arquivo JPEG, PNG ou WebP válido."
    );
  }

  private static void writeChunk(ByteArrayOutputStream out, String fourCc, byte[] payload) {
    writeChunk(out, fourCc, payload, 0, payload.length);
  }

  private static void writeChunk(
      ByteArrayOutputStream out,
      String fourCc,
      byte[] source,
      int offset,
      int length
  ) {
    out.writeBytes(fourCc.getBytes(StandardCharsets.US_ASCII));
    out.write(length & 0xFF);
    out.write((length >>> 8) & 0xFF);
    out.write((length >>> 16) & 0xFF);
    out.write((length >>> 24) & 0xFF);
    out.write(source, offset, length);
    if ((length & 1) == 1) {
      out.write(0);
    }
  }

  private static int readUint16LE(byte[] b, int offset) {
    return (b[offset] & 0xFF) | ((b[offset + 1] & 0xFF) << 8);
  }

  private static int readUint24LE(byte[] b, int offset) {
    return (b[offset] & 0xFF)
        | ((b[offset + 1] & 0xFF) << 8)
        | ((b[offset + 2] & 0xFF) << 16);
  }

  private static long readUint32LE(byte[] b, int offset) {
    return (b[offset] & 0xFFL)
        | ((b[offset + 1] & 0xFFL) << 8)
        | ((b[offset + 2] & 0xFFL) << 16)
        | ((b[offset + 3] & 0xFFL) << 24);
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
