package com.foodrush.api.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

import com.foodrush.api.exception.BusinessException;
import com.foodrush.api.model.PasswordResetToken;
import com.foodrush.api.model.User;
import com.foodrush.api.repository.PasswordResetTokenRepository;
import com.foodrush.api.repository.UserRepository;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

@ExtendWith(MockitoExtension.class)
class PasswordResetServiceTest {

  @Mock
  private UserRepository userRepository;

  @Mock
  private PasswordResetTokenRepository tokenRepository;

  @Mock
  private WhatsAppNotificationService whatsAppNotificationService;

  private PasswordEncoder passwordEncoder;
  private PasswordResetService service;

  private User user;

  @BeforeEach
  void setUp() {
    passwordEncoder = new BCryptPasswordEncoder();
    service = new PasswordResetService(
        userRepository,
        tokenRepository,
        passwordEncoder,
        whatsAppNotificationService
    );

    user = new User();
    user.setId(UUID.randomUUID());
    user.setEmail("cliente@foodrush.com");
    user.setPhone("11999998888");
    user.setPassword(passwordEncoder.encode("oldPassword123"));
  }

  @Test
  void requestReset_returnsGenericMessageWhenUserNotFound() {
    when(userRepository.findByEmail("naoexiste@foodrush.com")).thenReturn(Optional.empty());

    String message = service.requestReset("naoexiste@foodrush.com");

    assertTrue(message.contains("código de 6 dígitos"));
    verify(tokenRepository, never()).save(any());
    verify(whatsAppNotificationService, never()).sendText(anyString(), anyString());
  }

  @Test
  void requestReset_generatesHashedOtpAndSendsViaWhatsApp() {
    when(userRepository.findByEmail("cliente@foodrush.com")).thenReturn(Optional.of(user));
    when(tokenRepository.findAllByUserIdAndUsedFalse(user.getId())).thenReturn(List.of());
    when(whatsAppNotificationService.sendText(anyString(), anyString())).thenReturn(true);

    String message = service.requestReset("cliente@foodrush.com");

    assertTrue(message.contains("WhatsApp"));
    ArgumentCaptor<PasswordResetToken> tokenCaptor = ArgumentCaptor.forClass(PasswordResetToken.class);
    verify(tokenRepository).save(tokenCaptor.capture());

    PasswordResetToken saved = tokenCaptor.getValue();
    assertFalse(saved.getUsed());
    assertEquals(0, saved.getAttempts());
    assertTrue(saved.getExpiresAt().isAfter(OffsetDateTime.now()));

    ArgumentCaptor<String> msgCaptor = ArgumentCaptor.forClass(String.class);
    verify(whatsAppNotificationService).sendText(eq("11999998888"), msgCaptor.capture());
    assertTrue(msgCaptor.getValue().contains("código de recuperação"));
  }

  @Test
  void confirmReset_updatesPasswordWhenOtpMatches() {
    String otp = "123456";
    PasswordResetToken token = PasswordResetToken.builder()
        .id(UUID.randomUUID())
        .user(user)
        .codeHash(passwordEncoder.encode(otp))
        .expiresAt(OffsetDateTime.now().plusMinutes(5))
        .attempts(0)
        .used(false)
        .build();

    when(userRepository.findByEmail("cliente@foodrush.com")).thenReturn(Optional.of(user));
    when(tokenRepository.findTopByUserIdAndUsedFalseOrderByCreatedAtDesc(user.getId()))
        .thenReturn(Optional.of(token));

    service.confirmReset("cliente@foodrush.com", otp, "novaSenha123");

    assertTrue(token.getUsed());
    assertTrue(passwordEncoder.matches("novaSenha123", user.getPassword()));
    verify(userRepository).save(user);
    verify(tokenRepository).save(token);
  }

  @Test
  void confirmReset_incrementsAttemptsAndLocksAfterFiveFailures() {
    PasswordResetToken token = PasswordResetToken.builder()
        .id(UUID.randomUUID())
        .user(user)
        .codeHash(passwordEncoder.encode("654321"))
        .expiresAt(OffsetDateTime.now().plusMinutes(5))
        .attempts(4)
        .used(false)
        .build();

    when(userRepository.findByEmail("cliente@foodrush.com")).thenReturn(Optional.of(user));
    when(tokenRepository.findTopByUserIdAndUsedFalseOrderByCreatedAtDesc(user.getId()))
        .thenReturn(Optional.of(token));

    assertThrows(
        BusinessException.class,
        () -> service.confirmReset("cliente@foodrush.com", "000000", "novaSenha123")
    );

    assertEquals(5, token.getAttempts());
    assertTrue(token.getUsed());
    verify(userRepository, never()).save(any());
  }

  @Test
  void confirmReset_rejectsExpiredToken() {
    PasswordResetToken token = PasswordResetToken.builder()
        .id(UUID.randomUUID())
        .user(user)
        .codeHash(passwordEncoder.encode("123456"))
        .expiresAt(OffsetDateTime.now().minusMinutes(1))
        .attempts(0)
        .used(false)
        .build();

    when(userRepository.findByEmail("cliente@foodrush.com")).thenReturn(Optional.of(user));
    when(tokenRepository.findTopByUserIdAndUsedFalseOrderByCreatedAtDesc(user.getId()))
        .thenReturn(Optional.of(token));

    BusinessException ex = assertThrows(
        BusinessException.class,
        () -> service.confirmReset("cliente@foodrush.com", "123456", "novaSenha123")
    );

    assertTrue(ex.getMessage().contains("expir"));
    assertTrue(token.getUsed());
  }
}
