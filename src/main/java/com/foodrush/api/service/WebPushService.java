package com.foodrush.api.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.foodrush.api.dto.request.PushSubscriptionRequestDTO;
import com.foodrush.api.dto.response.NotificationEventDTO;
import com.foodrush.api.model.PushSubscription;
import com.foodrush.api.model.User;
import com.foodrush.api.repository.PushSubscriptionRepository;
import jakarta.annotation.PostConstruct;
import java.security.Security;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;
import nl.martijndwars.webpush.Notification;
import nl.martijndwars.webpush.PushService;
import nl.martijndwars.webpush.Subscription;
import org.apache.http.HttpResponse;
import org.bouncycastle.jce.provider.BouncyCastleProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
public class WebPushService {

  private final PushSubscriptionRepository pushSubscriptionRepository;
  private final ObjectMapper objectMapper;
  private final String publicKey;
  private final String privateKey;
  private final String subject;

  private PushService pushService;

  public WebPushService(
      PushSubscriptionRepository pushSubscriptionRepository,
      ObjectMapper objectMapper,
      @Value("${app.webpush.public-key:}") String publicKey,
      @Value("${app.webpush.private-key:}") String privateKey,
      @Value("${app.webpush.subject:mailto:suporte@foodrush.com.br}") String subject
  ) {
    this.pushSubscriptionRepository = pushSubscriptionRepository;
    this.objectMapper = objectMapper;
    this.publicKey = publicKey != null ? publicKey.trim() : "";
    this.privateKey = privateKey != null ? privateKey.trim() : "";
    this.subject = subject != null ? subject.trim() : "mailto:suporte@foodrush.com.br";
  }

  @PostConstruct
  void init() {
    if (Security.getProvider(BouncyCastleProvider.PROVIDER_NAME) == null) {
      Security.addProvider(new BouncyCastleProvider());
    }
    if (!publicKey.isBlank() && !privateKey.isBlank()) {
      try {
        this.pushService = new PushService(publicKey, privateKey, subject);
        log.info("WebPushService inicializado com chaves VAPID configuradas.");
      } catch (Exception ex) {
        log.warn("Chaves VAPID inválidas; Web Push desativado: {}", ex.getMessage());
        this.pushService = null;
      }
    } else {
      log.info("Chaves VAPID não configuradas (VAPID_PUBLIC_KEY / VAPID_PRIVATE_KEY); Web Push aguardando configuração.");
    }
  }

  public boolean isEnabled() {
    return pushService != null && !publicKey.isBlank();
  }

  public String getPublicKey() {
    return publicKey;
  }

  @Transactional
  public void subscribe(User user, PushSubscriptionRequestDTO dto) {
    PushSubscription existing = pushSubscriptionRepository
        .findByEndpoint(dto.endpoint())
        .orElse(null);

    if (existing != null) {
      existing.setUser(user);
      existing.setP256dh(dto.p256dh());
      existing.setAuth(dto.auth());
      pushSubscriptionRepository.save(existing);
      return;
    }

    PushSubscription created = PushSubscription.builder()
        .user(user)
        .endpoint(dto.endpoint())
        .p256dh(dto.p256dh())
        .auth(dto.auth())
        .build();
    pushSubscriptionRepository.save(created);
  }

  @Transactional
  public void unsubscribe(UUID userId, String endpoint) {
    if (endpoint == null || endpoint.isBlank()) return;
    pushSubscriptionRepository.deleteByEndpointAndUserId(endpoint, userId);
  }

  @Transactional
  public void sendToUser(UUID userId, NotificationEventDTO event) {
    if (!isEnabled() || userId == null || event == null) return;

    List<PushSubscription> subscriptions = pushSubscriptionRepository.findAllByUserId(userId);
    if (subscriptions.isEmpty()) return;

    String url = "RESTAURANT".equals(event.audience()) && "NEW_PAID_ORDER".equals(event.type())
        ? "/kds"
        : "/orders/" + event.orderId();

    String jsonPayload;
    try {
      jsonPayload = objectMapper.writeValueAsString(Map.of(
          "title", event.title(),
          "body", event.message(),
          "url", url,
          "orderId", event.orderId() != null ? event.orderId().toString() : "",
          "type", event.type()
      ));
    } catch (Exception ex) {
      return;
    }

    for (PushSubscription sub : subscriptions) {
      try {
        Subscription.Keys keys = new Subscription.Keys(sub.getP256dh(), sub.getAuth());
        Subscription webPushSub = new Subscription(sub.getEndpoint(), keys);
        HttpResponse response = pushService.send(new Notification(webPushSub, jsonPayload));
        int status = response != null && response.getStatusLine() != null
            ? response.getStatusLine().getStatusCode()
            : 201;

        if (status == 404 || status == 410) {
          pushSubscriptionRepository.delete(sub);
          log.debug("Assinatura Web Push expirada removida para userId={}", userId);
        }
      } catch (Exception ex) {
        log.warn("Falha ao enviar Web Push para userId={}: {}", userId, ex.getMessage());
      }
    }
  }
}
