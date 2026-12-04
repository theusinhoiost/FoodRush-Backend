package com.foodrush.api.controller;

import com.foodrush.api.dto.request.PushSubscriptionRequestDTO;
import com.foodrush.api.exception.BusinessException;
import com.foodrush.api.model.User;
import com.foodrush.api.repository.UserRepository;
import com.foodrush.api.service.NotificationSseService;
import com.foodrush.api.service.WebPushService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.security.Principal;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@RestController
@RequestMapping("/notifications")
@RequiredArgsConstructor
@Tag(
    name = "Notifications",
    description = "Real-time Server-Sent Events (SSE) stream for order status and kitchen alerts"
)
public class NotificationController {

  private final NotificationSseService notificationSseService;
  private final UserRepository userRepository;
  private final WebPushService webPushService;

  @GetMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
  @Operation(
      summary = "Subscribe to real-time order notifications (SSE)",
      description = "Opens a Server-Sent Events stream for the authenticated user (CLIENT, RESTAURANT, COURIER, or ADMIN) to receive live order status updates and KDS alerts.",
      security = @SecurityRequirement(name = "bearerAuth")
  )
  public SseEmitter stream(Principal principal) {
    User user = resolveUser(principal);
    return notificationSseService.subscribe(user.getId(), user.getRole());
  }

  @GetMapping("/push/vapid-public-key")
  @Operation(
      summary = "Get VAPID public key for Web Push",
      description = "Returns whether Web Push is enabled on the server and its VAPID public key.",
      security = @SecurityRequirement(name = "bearerAuth")
  )
  public ResponseEntity<Map<String, Object>> getVapidPublicKey() {
    return ResponseEntity.ok(Map.of(
        "enabled", webPushService.isEnabled(),
        "publicKey", webPushService.getPublicKey() != null ? webPushService.getPublicKey() : ""
    ));
  }

  @PostMapping("/push/subscribe")
  @Operation(
      summary = "Register a browser Web Push subscription",
      description = "Saves or updates the authenticated user's browser PushSubscription endpoint and encryption keys.",
      security = @SecurityRequirement(name = "bearerAuth")
  )
  public ResponseEntity<Void> subscribePush(
      @RequestBody @Valid PushSubscriptionRequestDTO dto,
      Principal principal
  ) {
    User user = resolveUser(principal);
    webPushService.subscribe(user, dto);
    return ResponseEntity.noContent().build();
  }

  @DeleteMapping("/push/unsubscribe")
  @Operation(
      summary = "Remove a browser Web Push subscription",
      description = "Deletes the authenticated user's Web Push subscription for the given endpoint.",
      security = @SecurityRequirement(name = "bearerAuth")
  )
  public ResponseEntity<Void> unsubscribePush(
      @RequestParam String endpoint,
      Principal principal
  ) {
    User user = resolveUser(principal);
    webPushService.unsubscribe(user.getId(), endpoint);
    return ResponseEntity.noContent().build();
  }

  private User resolveUser(Principal principal) {
    if (principal == null || principal.getName() == null) {
      throw new BusinessException("Usuário não autenticado para receber notificações.");
    }
    return userRepository
        .findByEmail(principal.getName())
        .orElseThrow(() -> new BusinessException("Usuário não encontrado."));
  }
}
