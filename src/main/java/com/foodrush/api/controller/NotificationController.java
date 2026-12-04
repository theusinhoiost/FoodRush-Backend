package com.foodrush.api.controller;

import com.foodrush.api.exception.BusinessException;
import com.foodrush.api.model.User;
import com.foodrush.api.repository.UserRepository;
import com.foodrush.api.service.NotificationSseService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.security.Principal;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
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

  @GetMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
  @Operation(
      summary = "Subscribe to real-time order notifications (SSE)",
      description = "Opens a Server-Sent Events stream for the authenticated user (CLIENT, RESTAURANT, COURIER, or ADMIN) to receive live order status updates and KDS alerts.",
      security = @SecurityRequirement(name = "bearerAuth")
  )
  public SseEmitter stream(Principal principal) {
    if (principal == null || principal.getName() == null) {
      throw new BusinessException("Usuário não autenticado para receber notificações.");
    }
    User user = userRepository
        .findByEmail(principal.getName())
        .orElseThrow(() -> new BusinessException("Usuário não encontrado."));
    return notificationSseService.subscribe(user.getId(), user.getRole());
  }
}
