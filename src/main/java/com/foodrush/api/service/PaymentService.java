package com.foodrush.api.service;

import com.foodrush.api.dto.request.CardPaymentRequestDTO;
import com.foodrush.api.dto.request.MercadoPagoWebhookRequestDTO;
import com.foodrush.api.dto.request.MpConnectCallbackRequestDTO;
import com.foodrush.api.dto.response.MercadoPagoOAuthTokenResponseDTO;
import com.foodrush.api.dto.response.PaymentResponseDTO;
import com.foodrush.api.dto.response.RestaurantResponseDTO;
import com.foodrush.api.enums.OrderStatus;
import com.foodrush.api.enums.PaymentMethod;
import com.foodrush.api.enums.PaymentStatus;
import com.foodrush.api.exception.BusinessException;
import com.foodrush.api.model.Order;
import com.foodrush.api.model.Payment;
import com.foodrush.api.model.Restaurant;
import com.foodrush.api.repository.OrderRepository;
import com.foodrush.api.repository.PaymentRepository;
import com.foodrush.api.repository.RestaurantRepository;
import com.mercadopago.client.common.IdentificationRequest;
import com.mercadopago.client.payment.PaymentClient;
import com.mercadopago.client.payment.PaymentCreateRequest;
import com.mercadopago.client.payment.PaymentPayerRequest;
import com.mercadopago.core.MPRequestOptions;
import com.mercadopago.exceptions.MPApiException;
import com.mercadopago.exceptions.MPException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
public class PaymentService {

  private final PaymentRepository paymentRepository;
  private final OrderRepository orderRepository;
  private final RestaurantRepository restaurantRepository;
  private final OrderService orderService;
  private final PaymentClient paymentClient;
  private final MercadoPagoOAuthClient mercadoPagoOAuthClient;
  private final StorageService storageService;

  @org.springframework.beans.factory.annotation.Autowired(required = false)
  private RestaurantSubscriptionService restaurantSubscriptionService;

  @Value("${mercadopago.notification-url:}")
  private String notificationUrl;

  @Value("${mercadopago.public-key:}")
  private String publicKey;

  @Value("${mercadopago.client-id:}")
  private String clientId;

  @Value("${mercadopago.redirect-uri:https://food-rush-web.vercel.app/profile}")
  private String redirectUri;

  @Value("${mercadopago.allow-quick-connect:false}")
  private boolean allowQuickConnect;

  public String getPublicKey() {
    return publicKey;
  }

  public boolean isAllowQuickConnect() {
    return allowQuickConnect;
  }

  @Transactional
  public PaymentResponseDTO createPixPayment(UUID orderId, String authenticatedCustomerEmail) {
    Order order = orderRepository.findById(orderId)
        .orElseThrow(() -> new BusinessException("Order not found with ID: " + orderId));

    if (!order.getCustomer().getEmail().equalsIgnoreCase(authenticatedCustomerEmail)) {
      throw new AccessDeniedException("User is not authorized to create payment for this order");
    }

    if (order.getStatus() != OrderStatus.CREATED) {
      throw new BusinessException("Cannot initiate payment: Order is in status '" + order.getStatus() + "'");
    }

    // Reuse existing pending payment with QR code if already generated
    Optional<Payment> existingPending = paymentRepository.findFirstByOrderIdOrderByCreatedAtDesc(orderId);
    if (existingPending.isPresent() && existingPending.get().getStatus() == PaymentStatus.PENDING) {
      log.info("Returning existing pending Pix payment for order ID: {}", orderId);
      return toDTO(existingPending.get());
    }

    String customerName = order.getCustomer().getName() != null ? order.getCustomer().getName().trim() : "Cliente";
    String[] nameParts = customerName.split("\\s+", 2);
    String firstName = nameParts[0];
    String lastName = nameParts.length > 1 ? nameParts[1] : firstName;

    PaymentPayerRequest.PaymentPayerRequestBuilder payerBuilder = PaymentPayerRequest.builder()
        .email(order.getCustomer().getEmail())
        .firstName(firstName)
        .lastName(lastName);

    String customerCpf = null;
    if (order.getCustomer().getCpf() != null && !order.getCustomer().getCpf().isBlank()) {
      customerCpf = order.getCustomer().getCpf().replaceAll("\\D", "");
    }
    if (customerCpf == null || customerCpf.length() != 11) {
      customerCpf = "52998224725"; // Fallback CPF for Mercado Pago Brasil Pix requirement
    }
    payerBuilder.identification(
        IdentificationRequest.builder()
            .type("CPF")
            .number(customerCpf)
            .build()
    );

    PaymentCreateRequest.PaymentCreateRequestBuilder requestBuilder = PaymentCreateRequest.builder()
        .transactionAmount(order.getTotal())
        .description("FoodRush Pedido #" + order.getId())
        .paymentMethodId("pix")
        .dateOfExpiration(OffsetDateTime.now().plusMinutes(30))
        .externalReference(order.getId().toString())
        .payer(payerBuilder.build());

    boolean hasSellerOAuth = order.getRestaurant() != null
        && order.getRestaurant().hasMercadoPagoSplitReady();

    if (hasSellerOAuth && !order.getRestaurant().isCommissionFree()) {
      BigDecimal rate = order.getRestaurant().getCommissionRate() != null
          ? order.getRestaurant().getCommissionRate()
          : new BigDecimal("10.00");
      BigDecimal marketplaceFee = order.getTotal().multiply(rate)
          .divide(new BigDecimal("100"), 2, RoundingMode.HALF_UP);
      requestBuilder.applicationFee(marketplaceFee);
    }

    if (notificationUrl != null && !notificationUrl.isBlank()) {
      requestBuilder.notificationUrl(notificationUrl);
    }

    com.mercadopago.resources.payment.Payment mpPayment;
    try {
      mpPayment = hasSellerOAuth
          ? paymentClient.create(requestBuilder.build(), MPRequestOptions.builder().accessToken(order.getRestaurant().getMpAccessToken()).build())
          : paymentClient.create(requestBuilder.build());
    } catch (MPApiException e) {
      String mpError = e.getApiResponse() != null ? e.getApiResponse().getContent() : e.getMessage();
      if (mpError != null && mpError.contains("application_fee")) {
        log.warn("Mercado Pago rejected application_fee (error 2059). Retrying directly without application_fee for order {}", orderId);
        requestBuilder.applicationFee(null);
        try {
          mpPayment = paymentClient.create(requestBuilder.build());
        } catch (Exception retryEx) {
          log.error("Retry without application_fee failed for order {}: {}", orderId, retryEx.getMessage(), retryEx);
          throw new BusinessException("Mercado Pago API error (" + e.getStatusCode() + "): " + mpError);
        }
      } else {
        log.error("Mercado Pago API error creating Pix payment for order {}: {} (Status {})", orderId, mpError, e.getStatusCode(), e);
        throw new BusinessException("Mercado Pago API error (" + e.getStatusCode() + "): " + mpError);
      }
    } catch (MPException e) {
      log.error("Mercado Pago SDK error creating Pix payment for order {}: {}", orderId, e.getMessage(), e);
      throw new BusinessException("Failed to generate Pix payment with Mercado Pago: " + e.getMessage());
    }

    String qrCode = null;
    String qrCodeBase64 = null;
    String ticketUrl = null;
    if (mpPayment.getPointOfInteraction() != null
        && mpPayment.getPointOfInteraction().getTransactionData() != null) {
      var tx = mpPayment.getPointOfInteraction().getTransactionData();
      qrCode = tx.getQrCode();
      qrCodeBase64 = tx.getQrCodeBase64();
      ticketUrl = tx.getTicketUrl();
    }

    PaymentStatus paymentStatus = mapMpStatus(mpPayment.getStatus());

    Payment payment = Payment.builder()
        .order(order)
        .externalId(mpPayment.getId() != null ? mpPayment.getId().toString() : null)
        .paymentMethod(PaymentMethod.PIX)
        .status(paymentStatus)
        .amount(order.getTotal())
        .qrCode(qrCode)
        .qrCodeBase64(qrCodeBase64)
        .ticketUrl(ticketUrl)
        .build();

    Payment savedPayment = paymentRepository.save(payment);
    log.info("Pix payment generated successfully with ID {} (MP ID: {}) for Order {}",
        savedPayment.getId(), savedPayment.getExternalId(), order.getId());

    if (paymentStatus == PaymentStatus.APPROVED) {
      orderService.updateStatus(order.getId(), OrderStatus.PAID);
    }

    return toDTO(savedPayment);
  }

  @Transactional
  public PaymentResponseDTO createCardPayment(UUID orderId, String authenticatedCustomerEmail, CardPaymentRequestDTO request) {
    Order order = orderRepository.findById(orderId)
        .orElseThrow(() -> new BusinessException("Order not found with ID: " + orderId));

    if (!order.getCustomer().getEmail().equalsIgnoreCase(authenticatedCustomerEmail)) {
      throw new AccessDeniedException("User is not authorized to create payment for this order");
    }

    if (order.getStatus() != OrderStatus.CREATED) {
      throw new BusinessException("Cannot initiate payment: Order is in status '" + order.getStatus() + "'");
    }

    String customerName = order.getCustomer().getName() != null ? order.getCustomer().getName().trim() : "Cliente";
    String[] nameParts = customerName.split("\\s+", 2);
    String firstName = nameParts[0];
    String lastName = nameParts.length > 1 ? nameParts[1] : firstName;

    PaymentPayerRequest.PaymentPayerRequestBuilder payerBuilder = PaymentPayerRequest.builder()
        .email(order.getCustomer().getEmail())
        .firstName(firstName)
        .lastName(lastName);

    if (order.getCustomer().getCpf() != null && !order.getCustomer().getCpf().isBlank()) {
      String cleanCpf = order.getCustomer().getCpf().replaceAll("\\D", "");
      payerBuilder.identification(
          IdentificationRequest.builder()
              .type("CPF")
              .number(cleanCpf)
              .build()
      );
    }

    PaymentCreateRequest.PaymentCreateRequestBuilder requestBuilder = PaymentCreateRequest.builder()
        .transactionAmount(order.getTotal())
        .token(request.token())
        .description("FoodRush Pedido #" + order.getId())
        .installments(request.installments())
        .paymentMethodId(request.paymentMethodId())
        .externalReference(order.getId().toString())
        .payer(payerBuilder.build());

    boolean hasSellerOAuth = order.getRestaurant() != null
        && order.getRestaurant().hasMercadoPagoSplitReady();

    if (hasSellerOAuth && !order.getRestaurant().isCommissionFree()) {
      BigDecimal rate = order.getRestaurant().getCommissionRate() != null
          ? order.getRestaurant().getCommissionRate()
          : new BigDecimal("10.00");
      BigDecimal marketplaceFee = order.getTotal().multiply(rate)
          .divide(new BigDecimal("100"), 2, RoundingMode.HALF_UP);
      requestBuilder.applicationFee(marketplaceFee);
    }

    if (request.issuerId() != null && !request.issuerId().isBlank()) {
      requestBuilder.issuerId(request.issuerId());
    }

    if (notificationUrl != null && !notificationUrl.isBlank()) {
      requestBuilder.notificationUrl(notificationUrl);
    }

    com.mercadopago.resources.payment.Payment mpPayment;
    try {
      mpPayment = hasSellerOAuth
          ? paymentClient.create(requestBuilder.build(), MPRequestOptions.builder().accessToken(order.getRestaurant().getMpAccessToken()).build())
          : paymentClient.create(requestBuilder.build());
    } catch (MPApiException e) {
      String mpError = e.getApiResponse() != null ? e.getApiResponse().getContent() : e.getMessage();
      if (mpError != null && mpError.contains("application_fee")) {
        log.warn("Mercado Pago rejected application_fee for card payment (error 2059). Retrying directly without application_fee for order {}", orderId);
        requestBuilder.applicationFee(null);
        try {
          mpPayment = paymentClient.create(requestBuilder.build());
        } catch (Exception retryEx) {
          log.error("Retry without application_fee failed for card order {}: {}", orderId, retryEx.getMessage(), retryEx);
          throw new BusinessException("Mercado Pago API error (" + e.getStatusCode() + "): " + mpError);
        }
      } else {
        log.error("Mercado Pago API error creating Card payment for order {}: {} (Status {})", orderId, mpError, e.getStatusCode(), e);
        throw new BusinessException("Mercado Pago API error (" + e.getStatusCode() + "): " + mpError);
      }
    } catch (MPException e) {
      log.error("Mercado Pago SDK error creating Card payment for order {}: {}", orderId, e.getMessage(), e);
      throw new BusinessException("Failed to process Card payment with Mercado Pago: " + e.getMessage());
    }

    PaymentStatus paymentStatus = mapMpStatus(mpPayment.getStatus());

    String lastFour = null;
    String brand = request.paymentMethodId();
    if (mpPayment.getCard() != null) {
      lastFour = mpPayment.getCard().getLastFourDigits();
    }

    Payment payment = Payment.builder()
        .order(order)
        .externalId(mpPayment.getId() != null ? mpPayment.getId().toString() : null)
        .paymentMethod(PaymentMethod.CREDIT_CARD)
        .status(paymentStatus)
        .amount(order.getTotal())
        .installments(request.installments())
        .cardLastFour(lastFour)
        .cardBrand(brand)
        .build();

    Payment savedPayment = paymentRepository.save(payment);
    log.info("Credit card payment processed with ID {} (MP ID: {}, Status: {}) for Order {}",
        savedPayment.getId(), savedPayment.getExternalId(), paymentStatus, order.getId());

    if (paymentStatus == PaymentStatus.APPROVED) {
      orderService.updateStatus(order.getId(), OrderStatus.PAID);
    }

    return toDTO(savedPayment);
  }

  @Transactional(readOnly = true)
  public PaymentResponseDTO getPaymentByOrderId(UUID orderId, String authenticatedUserEmail, boolean isAdmin) {
    Order order = orderRepository.findById(orderId)
        .orElseThrow(() -> new BusinessException("Order not found with ID: " + orderId));

    boolean isCustomer = order.getCustomer().getEmail().equalsIgnoreCase(authenticatedUserEmail);
    boolean isRestaurantOwner = order.getRestaurant().getOwner() != null
        && order.getRestaurant().getOwner().getEmail().equalsIgnoreCase(authenticatedUserEmail);

    if (!isCustomer && !isRestaurantOwner && !isAdmin) {
      throw new AccessDeniedException("User is not authorized to view payments for this order");
    }

    Payment payment = paymentRepository.findFirstByOrderIdOrderByCreatedAtDesc(orderId)
        .orElseThrow(() -> new BusinessException("No payment found for order: " + orderId));

    return toDTO(payment);
  }

  @Transactional
  public boolean processWebhookNotification(String topic, String resourceId, MercadoPagoWebhookRequestDTO payload) {
    String paymentIdStr = null;

    if (payload != null && payload.data() != null && payload.data().id() != null) {
      paymentIdStr = payload.data().id();
    } else if (resourceId != null && !resourceId.isBlank()) {
      paymentIdStr = resourceId;
    }

    if (paymentIdStr == null || paymentIdStr.isBlank()) {
      log.debug("Mercado Pago webhook received without payment identifier. Ignoring.");
      return false;
    }

    log.info("Processing Mercado Pago webhook for payment external ID: {}", paymentIdStr);

    Optional<Payment> existingPaymentOpt = paymentRepository.findByExternalIdWithOrder(paymentIdStr);
    String sellerAccessToken = existingPaymentOpt
        .map(Payment::getOrder)
        .map(Order::getRestaurant)
        .filter(r -> Boolean.TRUE.equals(r.getMpConnected()))
        .map(Restaurant::getMpAccessToken)
        .filter(token -> token != null && !token.isBlank())
        .orElse(null);

    com.mercadopago.resources.payment.Payment mpPayment;
    try {
      long mpPaymentId = Long.parseLong(paymentIdStr);
      if (sellerAccessToken != null) {
        try {
          mpPayment = paymentClient.get(mpPaymentId, MPRequestOptions.builder().accessToken(sellerAccessToken).build());
        } catch (Exception sellerEx) {
          log.warn("Failed to query payment {} with seller token, falling back to platform token: {}",
              paymentIdStr, sellerEx.getMessage());
          mpPayment = paymentClient.get(mpPaymentId);
        }
      } else {
        mpPayment = paymentClient.get(mpPaymentId);
      }
    } catch (Exception e) {
      log.error("Failed to query Mercado Pago payment details for ID {}: {}", paymentIdStr, e.getMessage());
      return false;
    }

    final String resolvedPaymentId = paymentIdStr;
    final com.mercadopago.resources.payment.Payment resolvedMpPayment = mpPayment;
    String externalId = resolvedMpPayment.getId() != null ? resolvedMpPayment.getId().toString() : resolvedPaymentId;

    if (restaurantSubscriptionService != null
        && resolvedMpPayment.getExternalReference() != null
        && resolvedMpPayment.getExternalReference().startsWith(RestaurantSubscriptionService.INVOICE_EXTERNAL_REF_PREFIX)) {
      return restaurantSubscriptionService.confirmInvoicePaymentByExternalRef(
          resolvedMpPayment.getExternalReference(),
          externalId,
          resolvedMpPayment.getStatus()
      );
    }

    Payment payment = existingPaymentOpt
        .or(() -> externalId.equals(resolvedPaymentId) ? Optional.empty() : paymentRepository.findByExternalIdWithOrder(externalId))
        .orElseGet(() -> {
          if (resolvedMpPayment.getExternalReference() != null) {
            try {
              UUID orderUuid = UUID.fromString(resolvedMpPayment.getExternalReference());
              return paymentRepository.findFirstByOrderIdOrderByCreatedAtDesc(orderUuid).orElse(null);
            } catch (IllegalArgumentException ignored) {}
          }
          return null;
        });

    if (payment == null) {
      log.warn("Payment record not found for external payment ID {}", externalId);
      return false;
    }

    PaymentStatus newStatus = mapMpStatus(mpPayment.getStatus());
    payment.setStatus(newStatus);
    payment.setExternalId(externalId);
    paymentRepository.save(payment);

    if (newStatus == PaymentStatus.APPROVED) {
      if (payment.getOrder().getStatus() == OrderStatus.CREATED) {
        log.info("Payment {} approved. Transitioning Order {} to PAID and triggering events.",
            payment.getId(), payment.getOrder().getId());
        orderService.updateStatus(payment.getOrder().getId(), OrderStatus.PAID);
      }
    } else if (newStatus == PaymentStatus.REJECTED || newStatus == PaymentStatus.CANCELLED) {
      log.warn("Payment {} status updated to {} for Order {}", payment.getId(), newStatus, payment.getOrder().getId());
    }

    return true;
  }

  public String getMpConnectAuthorizeUrl(UUID restaurantId, String authenticatedEmail) {
    Restaurant restaurant = restaurantRepository.findById(restaurantId)
        .orElseThrow(() -> new BusinessException("Restaurant not found with ID: " + restaurantId));

    if (!restaurant.getOwner().getEmail().equalsIgnoreCase(authenticatedEmail)) {
      throw new AccessDeniedException("User is not authorized to connect Mercado Pago for this restaurant");
    }

    if (clientId == null || clientId.isBlank()) {
      throw new BusinessException("Mercado Pago Client ID (MERCADOPAGO_CLIENT_ID) is not configured");
    }

    String encodedRedirectUri = URLEncoder.encode(redirectUri, StandardCharsets.UTF_8);
    return String.format(
        "https://auth.mercadopago.com/authorization?client_id=%s&response_type=code&platform_id=mp&state=%s&redirect_uri=%s",
        clientId.trim(), restaurantId, encodedRedirectUri
    );
  }

  @CacheEvict(value = "restaurants", allEntries = true)
  @Transactional
  public RestaurantResponseDTO quickConnectMpAccount(UUID restaurantId, String authenticatedEmail) {
    if (!allowQuickConnect) {
      throw new BusinessException(
          "Quick Connect test mode is disabled in this environment. Please connect using official Mercado Pago OAuth."
      );
    }

    Restaurant restaurant = restaurantRepository.findById(restaurantId)
        .orElseThrow(() -> new BusinessException("Restaurant not found with ID: " + restaurantId));

    if (!restaurant.getOwner().getEmail().equalsIgnoreCase(authenticatedEmail)) {
      throw new AccessDeniedException("User is not authorized to connect Mercado Pago for this restaurant");
    }

    String collectorId = "TEST-SELLER-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
    restaurant.setMpConnected(true);
    restaurant.setMpCollectorId(collectorId);
    restaurant.setMpConnectedAt(OffsetDateTime.now());
    Restaurant saved = restaurantRepository.save(restaurant);

    log.info("Quick connected Mercado Pago test account for restaurant {} ({}) with Collector ID: {}",
        saved.getId(), saved.getTradeName(), collectorId);

    return toRestaurantDTO(saved);
  }

  @CacheEvict(value = "restaurants", allEntries = true)
  @Transactional
  public RestaurantResponseDTO connectMpAccount(MpConnectCallbackRequestDTO request, String authenticatedEmail) {
    Restaurant restaurant = restaurantRepository.findById(request.restaurantId())
        .orElseThrow(() -> new BusinessException("Restaurant not found with ID: " + request.restaurantId()));

    if (!restaurant.getOwner().getEmail().equalsIgnoreCase(authenticatedEmail)) {
      throw new AccessDeniedException("User is not authorized to connect Mercado Pago for this restaurant");
    }

    if (request.code() != null && !request.code().isBlank()) {
      MercadoPagoOAuthTokenResponseDTO oauthResponse =
          mercadoPagoOAuthClient.exchangeAuthorizationCode(request.code().trim(), redirectUri);

      String collectorId = oauthResponse.userId() != null
          ? String.valueOf(oauthResponse.userId())
          : (request.collectorId() != null && !request.collectorId().isBlank()
              ? request.collectorId().trim()
              : null);

      restaurant.setMpConnected(true);
      restaurant.setMpAccessToken(oauthResponse.accessToken());
      restaurant.setMpRefreshToken(oauthResponse.refreshToken());
      restaurant.setMpCollectorId(collectorId);
      restaurant.setMpConnectedAt(OffsetDateTime.now());
      Restaurant saved = restaurantRepository.save(restaurant);

      log.info("Restaurant {} ({}) successfully connected Mercado Pago via OAuth with Collector ID: {}",
          saved.getId(), saved.getTradeName(), collectorId);

      return toRestaurantDTO(saved);
    }

    if (request.collectorId() != null && !request.collectorId().isBlank()) {
      String collectorId = request.collectorId().trim();
      restaurant.setMpConnected(true);
      restaurant.setMpCollectorId(collectorId);
      restaurant.setMpConnectedAt(OffsetDateTime.now());
      Restaurant saved = restaurantRepository.save(restaurant);

      log.warn("Restaurant {} ({}) connected with collectorId {} without OAuth code; split payments will use platform fallback",
          saved.getId(), saved.getTradeName(), collectorId);

      return toRestaurantDTO(saved);
    }

    throw new BusinessException("Authorization code is required to connect Mercado Pago account");
  }

  @CacheEvict(value = "restaurants", allEntries = true)
  @Transactional
  public RestaurantResponseDTO disconnectMpAccount(UUID restaurantId, String authenticatedEmail) {
    Restaurant restaurant = restaurantRepository.findById(restaurantId)
        .orElseThrow(() -> new BusinessException("Restaurant not found with ID: " + restaurantId));

    if (!restaurant.getOwner().getEmail().equalsIgnoreCase(authenticatedEmail)) {
      throw new AccessDeniedException("User is not authorized to disconnect Mercado Pago for this restaurant");
    }

    restaurant.setMpConnected(false);
    restaurant.setMpCollectorId(null);
    restaurant.setMpAccessToken(null);
    restaurant.setMpRefreshToken(null);
    restaurant.setMpConnectedAt(null);
    restaurant.setIsOpen(false);
    Restaurant saved = restaurantRepository.save(restaurant);

    log.info("Restaurant {} ({}) disconnected Mercado Pago account and was automatically closed",
        saved.getId(), saved.getTradeName());

    return toRestaurantDTO(saved);
  }

  private RestaurantResponseDTO toRestaurantDTO(Restaurant restaurant) {
    String imageUrl = storageService != null ? storageService.generatePresignedUrl(restaurant.getImageKey()) : null;
    String bannerUrl = storageService != null ? storageService.generatePresignedUrl(restaurant.getBannerKey()) : null;
    return RestaurantResponseDTO.fromEntity(restaurant, imageUrl, bannerUrl);
  }

  private PaymentStatus mapMpStatus(String mpStatus) {
    if (mpStatus == null) {
      return PaymentStatus.PENDING;
    }
    return switch (mpStatus.toLowerCase()) {
      case "approved" -> PaymentStatus.APPROVED;
      case "rejected" -> PaymentStatus.REJECTED;
      case "cancelled" -> PaymentStatus.CANCELLED;
      case "refunded", "charged_back" -> PaymentStatus.REFUNDED;
      default -> PaymentStatus.PENDING;
    };
  }

  private PaymentResponseDTO toDTO(Payment payment) {
    return new PaymentResponseDTO(
        payment.getId(),
        payment.getOrder().getId(),
        payment.getExternalId(),
        payment.getPaymentMethod(),
        payment.getStatus(),
        payment.getAmount(),
        payment.getInstallments(),
        payment.getCardLastFour(),
        payment.getCardBrand(),
        payment.getQrCode(),
        payment.getQrCodeBase64(),
        payment.getTicketUrl(),
        payment.getCreatedAt()
    );
  }
}
