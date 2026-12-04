package com.foodrush.api.service;

import com.foodrush.api.dto.response.NotificationEventDTO;
import com.foodrush.api.enums.OrderStatus;
import com.foodrush.api.enums.RoleType;
import com.foodrush.api.event.OrderStatusChangedEvent;
import com.foodrush.api.model.Restaurant;
import com.foodrush.api.model.User;
import com.foodrush.api.repository.RestaurantRepository;
import com.foodrush.api.repository.UserRepository;
import java.io.IOException;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@Slf4j
@Service
@RequiredArgsConstructor
public class NotificationSseService {

  private static final long SSE_TIMEOUT_MS = 30L * 60L * 1000L; // 30 minutes

  private final RestaurantRepository restaurantRepository;

  @Autowired(required = false)
  private WebPushService webPushService;

  @Autowired(required = false)
  private WhatsAppNotificationService whatsAppNotificationService;

  @Autowired(required = false)
  private UserRepository userRepository;

  private final Map<UUID, CopyOnWriteArrayList<SseEmitter>> emittersByUser =
      new ConcurrentHashMap<>();
  private final Set<UUID> adminSubscribers = ConcurrentHashMap.newKeySet();
  private final Set<UUID> courierSubscribers = ConcurrentHashMap.newKeySet();

  public SseEmitter subscribe(UUID userId, RoleType role) {
    SseEmitter emitter = new SseEmitter(SSE_TIMEOUT_MS);
    emittersByUser.computeIfAbsent(userId, k -> new CopyOnWriteArrayList<>()).add(emitter);

    if (role == RoleType.ADMIN) {
      adminSubscribers.add(userId);
    } else if (role == RoleType.COURIER) {
      courierSubscribers.add(userId);
    }

    Runnable cleanup = () -> removeEmitter(userId, emitter);
    emitter.onCompletion(cleanup);
    emitter.onTimeout(() -> {
      emitter.complete();
      cleanup.run();
    });
    emitter.onError(e -> cleanup.run());

    try {
      emitter.send(
          SseEmitter.event()
              .name("connected")
              .data(
                  Map.of(
                      "status", "connected",
                      "userId", userId.toString(),
                      "timestamp", OffsetDateTime.now().toString()
                  ),
                  MediaType.APPLICATION_JSON
              )
      );
    } catch (IOException ex) {
      cleanup.run();
    }

    log.debug("SSE conectado para userId={} (role={})", userId, role);
    return emitter;
  }

  public void sendToUser(UUID userId, NotificationEventDTO payload) {
    if (userId == null) return;
    dispatchWebPush(userId, payload);

    List<SseEmitter> emitters = emittersByUser.get(userId);
    if (emitters == null || emitters.isEmpty()) return;

    for (SseEmitter emitter : emitters) {
      try {
        emitter.send(
            SseEmitter.event()
                .id(payload.id())
                .name("notification")
                .data(payload, MediaType.APPLICATION_JSON)
        );
      } catch (IOException | IllegalStateException ex) {
        removeEmitter(userId, emitter);
      }
    }
  }

  public void notifyCustomer(OrderStatusChangedEvent event) {
    if (event == null || event.customerId() == null) return;

    String shortOrder = shortOrderId(event.orderId());
    String title = customerTitle(event.newStatus());
    String message = customerMessage(event.newStatus(), shortOrder);
    String type = event.newStatus() == OrderStatus.CANCELED
        ? "ORDER_CANCELED"
        : "ORDER_STATUS_CHANGED";

    NotificationEventDTO dto = new NotificationEventDTO(
        UUID.randomUUID().toString(),
        type,
        "CLIENT",
        event.orderId(),
        event.restaurantId(),
        event.customerId(),
        event.previousStatus(),
        event.newStatus(),
        title,
        message,
        event.occurredAt() != null ? event.occurredAt() : OffsetDateTime.now()
    );

    sendToUser(event.customerId(), dto);
    dispatchCustomerWhatsApp(event.customerId(), title, message);
  }

  @Transactional(readOnly = true)
  public void notifyRestaurant(OrderStatusChangedEvent event) {
    if (event == null || event.restaurantId() == null) return;

    Restaurant restaurant = restaurantRepository.findById(event.restaurantId()).orElse(null);
    if (restaurant == null || restaurant.getOwner() == null) return;

    UUID ownerId = restaurant.getOwner().getId();
    String shortOrder = shortOrderId(event.orderId());
    boolean isCanceled = event.newStatus() == OrderStatus.CANCELED;

    String type = isCanceled ? "ORDER_CANCELED" : "NEW_PAID_ORDER";
    String title = isCanceled
        ? "Pedido #" + shortOrder + " cancelado"
        : "Novo pedido pago (#" + shortOrder + ")";
    String message = isCanceled
        ? "O pedido #" + shortOrder + " em " + restaurant.getTradeName() + " foi cancelado."
        : "Novo pedido confirmado em " + restaurant.getTradeName() + ". Pronto para iniciar o preparo no KDS!";

    NotificationEventDTO dto = new NotificationEventDTO(
        UUID.randomUUID().toString(),
        type,
        "RESTAURANT",
        event.orderId(),
        event.restaurantId(),
        event.customerId(),
        event.previousStatus(),
        event.newStatus(),
        title,
        message,
        event.occurredAt() != null ? event.occurredAt() : OffsetDateTime.now()
    );

    sendToUser(ownerId, dto);
    dispatchRestaurantWhatsApp(restaurant, title, message);
    for (UUID adminId : adminSubscribers) {
      if (!adminId.equals(ownerId)) {
        sendToUser(adminId, dto);
      }
    }
  }

  public void notifyCouriers(OrderStatusChangedEvent event) {
    if (event == null || event.newStatus() != OrderStatus.READY) return;
    if (courierSubscribers.isEmpty()) return;

    String shortOrder = shortOrderId(event.orderId());
    NotificationEventDTO dto = new NotificationEventDTO(
        UUID.randomUUID().toString(),
        "ORDER_READY",
        "COURIER",
        event.orderId(),
        event.restaurantId(),
        event.customerId(),
        event.previousStatus(),
        event.newStatus(),
        "Pedido #" + shortOrder + " pronto para coleta",
        "Um pedido está pronto no restaurante aguardando entregador.",
        event.occurredAt() != null ? event.occurredAt() : OffsetDateTime.now()
    );

    for (UUID courierId : courierSubscribers) {
      sendToUser(courierId, dto);
    }
  }

  private void dispatchWebPush(UUID userId, NotificationEventDTO payload) {
    if (webPushService == null || !webPushService.isEnabled()) return;
    try {
      webPushService.sendToUser(userId, payload);
    } catch (Exception ex) {
      log.warn("Falha ao disparar Web Push para userId={}: {}", userId, ex.getMessage());
    }
  }

  private void dispatchCustomerWhatsApp(UUID customerId, String title, String message) {
    if (whatsAppNotificationService == null || !whatsAppNotificationService.isConfigured() || userRepository == null) {
      return;
    }
    try {
      userRepository.findById(customerId).map(User::getPhone).ifPresent(phone ->
          whatsAppNotificationService.sendText(phone, "*FoodRush* — " + title + "\n" + message)
      );
    } catch (Exception ex) {
      log.warn("Falha ao disparar WhatsApp para cliente {}: {}", customerId, ex.getMessage());
    }
  }

  private void dispatchRestaurantWhatsApp(Restaurant restaurant, String title, String message) {
    if (whatsAppNotificationService == null || !whatsAppNotificationService.isConfigured() || restaurant == null) {
      return;
    }
    try {
      String phone = restaurant.getOwner() != null ? restaurant.getOwner().getPhone() : null;
      if (phone != null && !phone.isBlank()) {
        whatsAppNotificationService.sendText(phone, "*FoodRush Parceiro* — " + title + "\n" + message);
      }
    } catch (Exception ex) {
      log.warn("Falha ao disparar WhatsApp para restaurante {}: {}", restaurant.getId(), ex.getMessage());
    }
  }

  private void removeEmitter(UUID userId, SseEmitter emitter) {
    CopyOnWriteArrayList<SseEmitter> list = emittersByUser.get(userId);
    if (list != null) {
      list.remove(emitter);
      if (list.isEmpty()) {
        emittersByUser.remove(userId);
        adminSubscribers.remove(userId);
        courierSubscribers.remove(userId);
      }
    }
  }

  private String shortOrderId(UUID orderId) {
    return orderId != null ? orderId.toString().substring(0, 8) : "--------";
  }

  private String customerTitle(OrderStatus status) {
    return switch (status) {
      case PAID -> "Pagamento confirmado!";
      case CONFIRMED -> "Pedido aceito pelo restaurante";
      case PREPARING -> "Seu pedido está sendo preparado";
      case READY -> "Pedido pronto para coleta";
      case IN_ROUTE -> "Seu pedido saiu para entrega!";
      case DELIVERED -> "Pedido entregue!";
      case CANCELED -> "Pedido cancelado";
      default -> "Atualização no seu pedido";
    };
  }

  private String customerMessage(OrderStatus status, String shortOrder) {
    return switch (status) {
      case PAID -> "O pagamento do pedido #" + shortOrder + " foi aprovado e enviado à cozinha.";
      case CONFIRMED -> "O restaurante confirmou o pedido #" + shortOrder + ".";
      case PREPARING -> "A cozinha já está preparando o pedido #" + shortOrder + ".";
      case READY -> "O pedido #" + shortOrder + " está pronto e aguardando o entregador.";
      case IN_ROUTE -> "O entregador já está a caminho com o pedido #" + shortOrder + ".";
      case DELIVERED -> "O pedido #" + shortOrder + " foi entregue. Bom apetite!";
      case CANCELED -> "O pedido #" + shortOrder + " foi cancelado.";
      default -> "O status do pedido #" + shortOrder + " foi atualizado para " + status + ".";
    };
  }
}
