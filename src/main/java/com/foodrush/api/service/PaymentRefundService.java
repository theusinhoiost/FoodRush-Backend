package com.foodrush.api.service;

import com.foodrush.api.enums.PaymentStatus;
import com.foodrush.api.exception.BusinessException;
import com.foodrush.api.model.Order;
import com.foodrush.api.model.Payment;
import com.foodrush.api.repository.PaymentRepository;
import com.mercadopago.client.payment.PaymentClient;
import com.mercadopago.core.MPRequestOptions;
import com.mercadopago.exceptions.MPApiException;
import com.mercadopago.exceptions.MPException;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
public class PaymentRefundService {

  private final PaymentRepository paymentRepository;
  private final PaymentClient paymentClient;

  @Transactional
  public boolean refundOrCancelOrderPayment(Order order) {
    Optional<Payment> latestPaymentOpt = paymentRepository.findFirstByOrderIdOrderByCreatedAtDesc(order.getId());
    if (latestPaymentOpt.isEmpty()) {
      return false;
    }

    Payment payment = latestPaymentOpt.get();

    if (payment.getStatus() == PaymentStatus.PENDING) {
      payment.setStatus(PaymentStatus.CANCELLED);
      paymentRepository.save(payment);
      log.info("Pending payment {} marked as CANCELLED for cancelled order {}", payment.getId(), order.getId());
      return false;
    }

    if (payment.getStatus() != PaymentStatus.APPROVED) {
      return payment.getStatus() == PaymentStatus.REFUNDED;
    }

    if (payment.getExternalId() == null || payment.getExternalId().isBlank()) {
      payment.setStatus(PaymentStatus.REFUNDED);
      paymentRepository.save(payment);
      return true;
    }

    long mpPaymentId;
    try {
      mpPaymentId = Long.parseLong(payment.getExternalId().trim());
    } catch (NumberFormatException e) {
      log.warn("Payment {} has non-numeric externalId '{}'; marking as REFUNDED locally",
          payment.getId(), payment.getExternalId());
      payment.setStatus(PaymentStatus.REFUNDED);
      paymentRepository.save(payment);
      return true;
    }

    boolean hasSellerToken = order.getRestaurant() != null && order.getRestaurant().hasMercadoPagoSplitReady();
    try {
      if (hasSellerToken) {
        try {
          paymentClient.refund(
              mpPaymentId,
              MPRequestOptions.builder().accessToken(order.getRestaurant().getMpAccessToken()).build()
          );
        } catch (MPApiException sellerEx) {
          log.warn("Mercado Pago refund with seller token failed for payment {} (status {}), retrying with platform token",
              mpPaymentId, sellerEx.getStatusCode());
          paymentClient.refund(mpPaymentId);
        }
      } else {
        paymentClient.refund(mpPaymentId);
      }
    } catch (MPApiException e) {
      String body = e.getApiResponse() != null ? e.getApiResponse().getContent() : e.getMessage();
      log.error("Mercado Pago API error refunding payment {} for order {}: {}", mpPaymentId, order.getId(), body, e);
      throw new BusinessException("Erro ao solicitar estorno automático no Mercado Pago: " + body);
    } catch (MPException e) {
      log.error("Mercado Pago SDK error refunding payment {} for order {}: {}", mpPaymentId, order.getId(), e.getMessage(), e);
      throw new BusinessException("Falha na comunicação com o Mercado Pago para estorno: " + e.getMessage());
    }

    payment.setStatus(PaymentStatus.REFUNDED);
    paymentRepository.save(payment);
    log.info("Payment {} (MP ID: {}) automatically refunded for cancelled order {}",
        payment.getId(), mpPaymentId, order.getId());
    return true;
  }
}
