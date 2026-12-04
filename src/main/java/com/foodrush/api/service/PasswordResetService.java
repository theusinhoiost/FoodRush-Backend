package com.foodrush.api.service;

import com.foodrush.api.exception.BusinessException;
import com.foodrush.api.model.PasswordResetToken;
import com.foodrush.api.model.User;
import com.foodrush.api.repository.PasswordResetTokenRepository;
import com.foodrush.api.repository.UserRepository;
import java.security.SecureRandom;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
public class PasswordResetService {

  private static final int OTP_TTL_MINUTES = 10;
  private static final int MAX_ATTEMPTS = 5;
  private static final SecureRandom SECURE_RANDOM = new SecureRandom();

  private final UserRepository userRepository;
  private final PasswordResetTokenRepository tokenRepository;
  private final PasswordEncoder passwordEncoder;
  private final WhatsAppNotificationService whatsAppNotificationService;

  @Transactional
  public String requestReset(String rawIdentifier) {
    String genericMessage =
        "Se existir uma conta vinculada a este e-mail ou celular, enviaremos um código de 6 dígitos no WhatsApp cadastrado.";

    Optional<User> userOpt = findUserByIdentifier(rawIdentifier);
    if (userOpt.isEmpty()) {
      return genericMessage;
    }

    User user = userOpt.get();

    // Invalidate any previous unused tokens for this user
    List<PasswordResetToken> previous = tokenRepository.findAllByUserIdAndUsedFalse(user.getId());
    for (PasswordResetToken old : previous) {
      old.setUsed(true);
    }
    if (!previous.isEmpty()) {
      tokenRepository.saveAll(previous);
    }

    String otp = String.format("%06d", SECURE_RANDOM.nextInt(1_000_000));
    PasswordResetToken token = PasswordResetToken.builder()
        .user(user)
        .codeHash(passwordEncoder.encode(otp))
        .expiresAt(OffsetDateTime.now().plusMinutes(OTP_TTL_MINUTES))
        .attempts(0)
        .used(false)
        .build();
    tokenRepository.save(token);

    String message = String.format(
        "FoodRush: seu código de recuperação de senha é *%s*. Ele expira em %d minutos. Não compartilhe este código.",
        otp, OTP_TTL_MINUTES
    );

    boolean sent = whatsAppNotificationService.sendText(user.getPhone(), message);
    if (!sent) {
      log.info("[PASSWORD RESET DEV/FALLBACK] Usuário {} ({}) -> OTP: {}", user.getEmail(), user.getPhone(), otp);
    }

    return genericMessage;
  }

  @Transactional
  public void confirmReset(String rawIdentifier, String code, String newPassword) {
    User user = findUserByIdentifier(rawIdentifier)
        .orElseThrow(() -> new BusinessException("Código inválido ou expirado."));

    PasswordResetToken token = tokenRepository
        .findTopByUserIdAndUsedFalseOrderByCreatedAtDesc(user.getId())
        .orElseThrow(() -> new BusinessException("Código inválido ou expirado."));

    if (token.getExpiresAt().isBefore(OffsetDateTime.now())) {
      token.setUsed(true);
      tokenRepository.save(token);
      throw new BusinessException("O código expirou. Solicite um novo código pelo WhatsApp.");
    }

    if (token.getAttempts() >= MAX_ATTEMPTS) {
      token.setUsed(true);
      tokenRepository.save(token);
      throw new BusinessException("Número máximo de tentativas excedido. Solicite um novo código.");
    }

    if (!passwordEncoder.matches(code.trim(), token.getCodeHash())) {
      int nextAttempts = token.getAttempts() + 1;
      token.setAttempts(nextAttempts);
      if (nextAttempts >= MAX_ATTEMPTS) {
        token.setUsed(true);
      }
      tokenRepository.save(token);
      throw new BusinessException("Código inválido. Verifique os 6 dígitos recebidos no WhatsApp.");
    }

    user.setPassword(passwordEncoder.encode(newPassword));
    userRepository.save(user);

    token.setUsed(true);
    tokenRepository.save(token);

    log.info("Senha redefinida com sucesso via OTP WhatsApp para {}", user.getEmail());
  }

  private Optional<User> findUserByIdentifier(String rawIdentifier) {
    if (rawIdentifier == null || rawIdentifier.isBlank()) {
      return Optional.empty();
    }
    String trimmed = rawIdentifier.trim();
    if (trimmed.contains("@")) {
      return userRepository.findByEmail(trimmed.toLowerCase());
    }
    String digits = trimmed.replaceAll("\\D", "");
    if (digits.startsWith("55") && digits.length() >= 12) {
      String withoutCountry = digits.substring(2);
      return userRepository.findByPhone(withoutCountry)
          .or(() -> userRepository.findByPhone(digits));
    }
    return userRepository.findByPhone(digits)
        .or(() -> userRepository.findByPhone(trimmed));
  }
}
