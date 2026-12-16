package com.foodrush.api.validation;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import java.util.regex.Pattern;

public class StrongPasswordValidator implements ConstraintValidator<StrongPassword, String> {

  private static final int MIN_LENGTH = 8;
  private static final Pattern UPPERCASE_PATTERN = Pattern.compile("[A-Z]");
  private static final Pattern SPECIAL_CHAR_PATTERN = Pattern.compile("[^A-Za-z0-9\\s]");

  @Override
  public boolean isValid(String value, ConstraintValidatorContext context) {
    if (value == null || value.isBlank()) {
      // Null/blank handling is delegated to @NotBlank where required
      return true;
    }
    return value.length() >= MIN_LENGTH
        && UPPERCASE_PATTERN.matcher(value).find()
        && SPECIAL_CHAR_PATTERN.matcher(value).find();
  }
}
