package com.foodrush.api.service;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class WhatsAppNotificationServiceTest {

  @Test
  void isConfigured_returnsFalseForNoneProvider() {
    WhatsAppNotificationService service =
        new WhatsAppNotificationService("none", "", "", "foodrush", "");

    assertFalse(service.isConfigured());
    assertFalse(service.sendText("11999998888", "Teste"));
  }

  @Test
  void isConfigured_validatesEvolutionRequiredFields() {
    WhatsAppNotificationService incomplete =
        new WhatsAppNotificationService("evolution", "https://evo.local", "", "foodrush", "");
    assertFalse(incomplete.isConfigured());

    WhatsAppNotificationService configured =
        new WhatsAppNotificationService("evolution", "https://evo.local/", "secret-key", "foodrush", "");
    assertTrue(configured.isConfigured());
  }

  @Test
  void isConfigured_validatesMetaRequiredFields() {
    WhatsAppNotificationService incomplete =
        new WhatsAppNotificationService("meta", "https://graph.facebook.com/v20.0", "token", "", "");
    assertFalse(incomplete.isConfigured());

    WhatsAppNotificationService configured =
        new WhatsAppNotificationService("meta", "https://graph.facebook.com/v20.0", "token", "", "1234567890");
    assertTrue(configured.isConfigured());
  }

  @Test
  void normalizeBrazilianPhone_addsCountryCodeWhenMissing() {
    WhatsAppNotificationService service =
        new WhatsAppNotificationService("none", "", "", "foodrush", "");

    assertEquals("5511999998888", service.normalizeBrazilianPhone("(11) 99999-8888"));
    assertEquals("5511999998888", service.normalizeBrazilianPhone("+55 11 99999-8888"));
    assertNull(service.normalizeBrazilianPhone("123"));
    assertNull(service.normalizeBrazilianPhone(null));
  }
}
