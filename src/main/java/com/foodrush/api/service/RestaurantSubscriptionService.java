package com.foodrush.api.service;

import com.foodrush.api.dto.response.RestaurantBillingResponseDTO;
import com.foodrush.api.dto.response.RestaurantInvoiceResponseDTO;
import com.foodrush.api.enums.BillingModel;
import com.foodrush.api.enums.InvoiceStatus;
import com.foodrush.api.enums.SubscriptionStatus;
import com.foodrush.api.exception.BusinessException;
import com.foodrush.api.model.Restaurant;
import com.foodrush.api.model.RestaurantInvoice;
import com.foodrush.api.repository.RestaurantInvoiceRepository;
import com.foodrush.api.repository.RestaurantRepository;
import com.mercadopago.client.payment.PaymentClient;
import com.mercadopago.client.payment.PaymentCreateRequest;
import com.mercadopago.client.payment.PaymentPayerRequest;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
public class RestaurantSubscriptionService {

  public static final String INVOICE_EXTERNAL_REF_PREFIX = "SUB:";

  private final RestaurantRepository restaurantRepository;
  private final RestaurantInvoiceRepository invoiceRepository;

  @Value("${mercadopago.access-token:}")
  private String platformAccessToken;

  @Value("${mercadopago.notification-url:}")
  private String notificationUrl;

  @Transactional(readOnly = true)
  public RestaurantBillingResponseDTO getBillingSummary(UUID restaurantId, String authenticatedEmail) {
    Restaurant restaurant = findAndAuthorize(restaurantId, authenticatedEmail);
    List<RestaurantInvoiceResponseDTO> invoices = invoiceRepository
        .findByRestaurantIdOrderByCreatedAtDesc(restaurantId)
        .stream()
        .map(this::toInvoiceDTO)
        .toList();

    return new RestaurantBillingResponseDTO(
        restaurant.getId(),
        restaurant.getTradeName(),
        restaurant.getBillingModel() != null ? restaurant.getBillingModel() : BillingModel.COMMISSION,
        restaurant.getCommissionRate(),
        restaurant.getMonthlyFee(),
        restaurant.getSubscriptionStatus() != null ? restaurant.getSubscriptionStatus() : SubscriptionStatus.ACTIVE,
        restaurant.getSubscriptionExpiresAt(),
        restaurant.isInActiveTrial(),
        restaurant.getTrialDaysRemaining(),
        restaurant.isCommissionFree(),
        invoices
    );
  }

  @Transactional
  public RestaurantInvoiceResponseDTO generateMonthlyPixInvoice(UUID restaurantId, String authenticatedEmail) {
    Restaurant restaurant = findAndAuthorize(restaurantId, authenticatedEmail);
    BigDecimal amount = restaurant.getMonthlyFee() != null && restaurant.getMonthlyFee().compareTo(BigDecimal.ZERO) > 0
        ? restaurant.getMonthlyFee()
        : new BigDecimal("99.90");

    String currentMonth = YearMonth.now().toString();
    RestaurantInvoice existingPending = invoiceRepository
        .findFirstByRestaurantIdAndReferenceMonthAndStatus(restaurantId, currentMonth, InvoiceStatus.PENDING)
        .orElse(null);

    if (existingPending != null && existingPending.getQrCode() != null && !existingPending.getQrCode().isBlank()) {
      return toInvoiceDTO(existingPending);
    }

    RestaurantInvoice invoice = existingPending != null
        ? existingPending
        : invoiceRepository.save(
            RestaurantInvoice.builder()
                .restaurant(restaurant)
                .referenceMonth(currentMonth)
                .amount(amount)
                .status(InvoiceStatus.PENDING)
                .dueDate(OffsetDateTime.now().plusDays(3))
                .build()
        );

    String externalRef = INVOICE_EXTERNAL_REF_PREFIX + invoice.getId();
    if (platformAccessToken != null && !platformAccessToken.isBlank()) {
      try {
        PaymentClient paymentClient = new PaymentClient();
        String ownerEmail = restaurant.getOwner() != null && restaurant.getOwner().getEmail() != null
            ? restaurant.getOwner().getEmail()
            : "parceiro@foodrush.com";

        PaymentCreateRequest.PaymentCreateRequestBuilder builder = PaymentCreateRequest.builder()
            .transactionAmount(amount)
            .description("FoodRush Mensalidade " + currentMonth + " - " + restaurant.getTradeName())
            .paymentMethodId("pix")
            .dateOfExpiration(OffsetDateTime.now().plusHours(24))
            .externalReference(externalRef)
            .payer(PaymentPayerRequest.builder().email(ownerEmail).build());

        if (notificationUrl != null && !notificationUrl.isBlank()) {
          builder.notificationUrl(notificationUrl);
        }

        com.mercadopago.resources.payment.Payment mpPayment = paymentClient.create(builder.build());
        if (mpPayment.getId() != null) {
          invoice.setMpPaymentId(mpPayment.getId().toString());
        }
        if (mpPayment.getPointOfInteraction() != null
            && mpPayment.getPointOfInteraction().getTransactionData() != null) {
          invoice.setQrCode(mpPayment.getPointOfInteraction().getTransactionData().getQrCode());
        }
      } catch (Exception ex) {
        log.warn("Falha ao gerar Pix de mensalidade no Mercado Pago para {}: {}", restaurantId, ex.getMessage());
        throw new BusinessException("Não foi possível gerar o Pix da mensalidade no Mercado Pago: " + ex.getMessage());
      }
    } else {
      invoice.setQrCode("00020126580014br.gov.bcb.pix0136foodrush-mensalidade-" + invoice.getId());
    }

    RestaurantInvoice saved = invoiceRepository.save(invoice);
    return toInvoiceDTO(saved);
  }

  @Transactional
  public boolean confirmInvoicePaymentByExternalRef(String externalReference, String mpPaymentId, String mpStatus) {
    if (externalReference == null || !externalReference.startsWith(INVOICE_EXTERNAL_REF_PREFIX)) {
      return false;
    }

    String rawUuid = externalReference.substring(INVOICE_EXTERNAL_REF_PREFIX.length());
    UUID invoiceId;
    try {
      invoiceId = UUID.fromString(rawUuid);
    } catch (IllegalArgumentException ex) {
      return false;
    }

    RestaurantInvoice invoice = invoiceRepository.findById(invoiceId).orElse(null);
    if (invoice == null) {
      return false;
    }

    if (mpPaymentId != null && !mpPaymentId.isBlank()) {
      invoice.setMpPaymentId(mpPaymentId);
    }

    if ("approved".equalsIgnoreCase(mpStatus) && invoice.getStatus() != InvoiceStatus.PAID) {
      OffsetDateTime now = OffsetDateTime.now();
      invoice.setStatus(InvoiceStatus.PAID);
      invoice.setPaidAt(now);
      invoiceRepository.save(invoice);

      Restaurant restaurant = invoice.getRestaurant();
      OffsetDateTime currentExpiry = restaurant.getSubscriptionExpiresAt();
      OffsetDateTime base = (currentExpiry != null && currentExpiry.isAfter(now)) ? currentExpiry : now;
      restaurant.setBillingModel(BillingModel.SUBSCRIPTION);
      restaurant.setSubscriptionStatus(SubscriptionStatus.ACTIVE);
      restaurant.setSubscriptionExpiresAt(base.plusDays(30));
      restaurantRepository.save(restaurant);

      log.info("Mensalidade {} paga para restaurante {} ({}). Válida até {}",
          invoice.getId(), restaurant.getId(), restaurant.getTradeName(), restaurant.getSubscriptionExpiresAt());
    } else {
      invoiceRepository.save(invoice);
    }

    return true;
  }

  private Restaurant findAndAuthorize(UUID restaurantId, String authenticatedEmail) {
    Restaurant restaurant = restaurantRepository.findById(restaurantId)
        .orElseThrow(() -> new BusinessException("Restaurante não encontrado com o ID: " + restaurantId));

    if (!isAdmin() && (restaurant.getOwner() == null
        || authenticatedEmail == null
        || !restaurant.getOwner().getEmail().equalsIgnoreCase(authenticatedEmail))) {
      throw new AccessDeniedException("Você não tem permissão para acessar a assinatura deste restaurante.");
    }
    return restaurant;
  }

  private boolean isAdmin() {
    Authentication auth = SecurityContextHolder.getContext().getAuthentication();
    if (auth == null) return false;
    return auth.getAuthorities().stream()
        .anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
  }

  private RestaurantInvoiceResponseDTO toInvoiceDTO(RestaurantInvoice inv) {
    return new RestaurantInvoiceResponseDTO(
        inv.getId(),
        inv.getReferenceMonth(),
        inv.getAmount(),
        inv.getStatus(),
        inv.getMpPaymentId(),
        inv.getQrCode(),
        inv.getDueDate(),
        inv.getPaidAt(),
        inv.getCreatedAt()
    );
  }
}
