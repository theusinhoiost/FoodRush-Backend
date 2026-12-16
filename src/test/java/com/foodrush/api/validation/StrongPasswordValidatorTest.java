package com.foodrush.api.validation;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class StrongPasswordValidatorTest {

  private final StrongPasswordValidator validator = new StrongPasswordValidator();

  @Test
  void rejectsWeakPasswords() {
    assertFalse(validator.isValid("123456", null));
    assertFalse(validator.isValid("12345678", null));
    assertFalse(validator.isValid("abcdefg!", null)); // no uppercase
    assertFalse(validator.isValid("Abcdefgh", null)); // no special char
    assertFalse(validator.isValid("Ab1@567", null));  // only 7 chars
  }

  @Test
  void acceptsStrongPasswords() {
    assertTrue(validator.isValid("FoodRush@2026", null));
    assertTrue(validator.isValid("Senha#123", null));
    assertTrue(validator.isValid("A!bcdefg", null));
  }

  @Test
  void delegatesNullAndBlankToNotBlank() {
    assertTrue(validator.isValid(null, null));
    assertTrue(validator.isValid("", null));
  }
}
