package com.foodrush.api.producer;

import com.foodrush.api.config.RabbitMQConfig;
import com.foodrush.api.enums.OrderStatus;
import com.foodrush.api.event.OrderStatusChangedEvent;
import com.foodrush.api.service.NotificationSseService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class OrderEventProducer {

    private final RabbitTemplate rabbitTemplate;
    private final NotificationSseService notificationSseService;

    /**
     * Publica o evento no RabbitMQ utilizando a Topic Exchange.
     * A routing key é gerada dinamicamente com base no novo status: "order.<status_em_minusculo>"
     * Exemplo: order.paid, order.ready, order.in_route
     * Caso o RabbitMQ esteja indisponível, faz fallback direto para notificações SSE
     * sem interromper ou reverter a transação do pedido.
     */
    public void publishStatusChanged(OrderStatusChangedEvent event) {
        String routingKey = "order." + event.newStatus().name().toLowerCase();
        log.info("Publicando evento no RabbitMQ [Exchange: {}, RoutingKey: {}]: {}",
                RabbitMQConfig.ORDERS_EXCHANGE, routingKey, event);

        try {
            rabbitTemplate.convertAndSend(RabbitMQConfig.ORDERS_EXCHANGE, routingKey, event);
        } catch (AmqpException ex) {
            log.warn("RabbitMQ indisponível ao publicar evento '{}' para o pedido {}. Despachando notificações SSE diretamente. Causa: {}",
                    routingKey, event.orderId(), ex.getMessage());
            dispatchDirectSseFallback(event);
        }
    }

    private void dispatchDirectSseFallback(OrderStatusChangedEvent event) {
        try {
            notificationSseService.notifyCustomer(event);
            if (event.newStatus() == OrderStatus.PAID || event.newStatus() == OrderStatus.CANCELED) {
                notificationSseService.notifyRestaurant(event);
            }
            if (event.newStatus() == OrderStatus.READY) {
                notificationSseService.notifyCouriers(event);
            }
        } catch (Exception fallbackEx) {
            log.warn("Falha no fallback direto de notificação SSE para o pedido {}: {}",
                    event.orderId(), fallbackEx.getMessage());
        }
    }
}

