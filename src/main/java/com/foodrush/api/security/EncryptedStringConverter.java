package com.foodrush.api.security;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

/**
 * JPA AttributeConverter that transparently encrypts entity fields before persisting to PostgreSQL
 * and decrypts them when reading back, using AES-256-GCM via {@link DataEncryptionService}.
 */
@Converter
public class EncryptedStringConverter implements AttributeConverter<String, String> {

  private static volatile DataEncryptionService encryptionService;

  static void setEncryptionService(DataEncryptionService service) {
    encryptionService = service;
  }

  @Override
  public String convertToDatabaseColumn(String attribute) {
    if (attribute == null || encryptionService == null) {
      return attribute;
    }
    return encryptionService.encrypt(attribute);
  }

  @Override
  public String convertToEntityAttribute(String dbData) {
    if (dbData == null || encryptionService == null) {
      return dbData;
    }
    return encryptionService.decrypt(dbData);
  }
}
