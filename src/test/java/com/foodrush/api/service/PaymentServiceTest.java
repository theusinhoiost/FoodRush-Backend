package com.foodrush.api.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import com.foodrush.api.dto.request.CardPaymentRequestDTO;
import com.foodrush.api.dto.request.MercadoPagoWebhookRequestDTO;
import com.foodrush.api.dto.request.MpConnectCallbackRequestDTO;
import com.foodrush.api.dto.response.MercadoPagoOAuthTokenResponseDTO;
import com.foodrush.api.dto.response.PaymentResponseDTO;
import com.foodrush.api.dto.response.RestaurantResponseDTO;
import com.foodrush.api.enums.OrderStatus;
import com.foodrush.api.enums.PaymentMethod;
import com.foodrush.api.enums.PaymentStatus;
import com.foodrush.api.enums.RoleType;
import com.foodrush.api.exception.BusinessException;
import com.foodrush.api.model.Order;
import com.foodrush.api.model.Payment;
import com.foodrush.api.model.Restaurant;
import com.foodrush.api.model.User;
import com.foodrush.api.repository.OrderRepository;
import com.foodrush.api.repository.PaymentRepository;
import com.mercadopago.client.payment.PaymentClient;
import com.mercadopago.client.payment.PaymentCreateRequest;
import com.mercadopago.exceptions.MPApiException;
import com.mercadopago.resources.payment.PaymentPointOfInteraction;
import com.mercadopago.resources.payment.PaymentTransactionData;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class PaymentServiceTest {

  @Mock
  private PaymentRepository paymentRepository;

  @Mock
  private OrderRepository orderRepository;

  @Mock
  private com.foodrush.api.repository.RestaurantRepository restaurantRepository;

  @Mock
  private OrderService orderService;

  @Mock
  private PaymentClient paymentClient;

  @Mock
  private MercadoPagoOAuthClient mercadoPagoOAuthClient;

  @Mock
  private StorageService storageService;

  @InjectMocks
  private PaymentService paymentService;

  private User customer;
  private User restaurantOwner;
  private Restaurant restaurant;
  private Order order;

  @BeforeEach
  void setUp() {
    customer = User.builder()
        .id(UUID.randomUUID())
        .name("João Silva")
        .email("joao.silva@email.com")
        .role(RoleType.CLIENT)
        .cpf("12345678900")
        .build();

    restaurantOwner = User.builder()
        .id(UUID.randomUUID())
        .name("Maria Restaurante")
        .email("maria@restaurante.com")
        .role(RoleType.RESTAURANT)
        .build();

    restaurant = Restaurant.builder()
        .id(UUID.randomUUID())
        .tradeName("Pizzaria Bella")
        .owner(restaurantOwner)
        .build();

    order = Order.builder()
        .id(UUID.randomUUID())
        .customer(customer)
        .restaurant(restaurant)
        .status(OrderStatus.CREATED)
        .total(new BigDecimal("49.90"))
        .createdAt(OffsetDateTime.now())
        .build();
  }

  @Test
  @DisplayName("Should create Pix payment successfully with Mercado Pago SDK")
  void shouldCreatePixPaymentSuccessfully() throws Exception {
    when(orderRepository.findById(order.getId())).thenReturn(Optional.of(order));
    when(paymentRepository.findFirstByOrderIdOrderByCreatedAtDesc(order.getId())).thenReturn(Optional.empty());

    com.mercadopago.resources.payment.Payment mpPayment = mock(com.mercadopago.resources.payment.Payment.class);
    PaymentPointOfInteraction poi = mock(PaymentPointOfInteraction.class);
    PaymentTransactionData txData = mock(PaymentTransactionData.class);

    when(mpPayment.getId()).thenReturn(123456789L);
    when(mpPayment.getStatus()).thenReturn("pending");
    when(mpPayment.getPointOfInteraction()).thenReturn(poi);
    when(poi.getTransactionData()).thenReturn(txData);
    when(txData.getQrCode()).thenReturn("00020126580014br.gov.bcb.pix...");
    when(txData.getQrCodeBase64()).thenReturn("iVBORw0KGgoAAAANSUhEUgAA...");
    when(txData.getTicketUrl()).thenReturn("https://mercadopago.com/ticket/123456789");

    when(paymentClient.create(any(PaymentCreateRequest.class))).thenReturn(mpPayment);

    Payment savedEntity = Payment.builder()
        .id(UUID.randomUUID())
        .order(order)
        .externalId("123456789")
        .paymentMethod(PaymentMethod.PIX)
        .status(PaymentStatus.PENDING)
        .amount(order.getTotal())
        .qrCode("00020126580014br.gov.bcb.pix...")
        .qrCodeBase64("iVBORw0KGgoAAAANSUhEUgAA...")
        .ticketUrl("https://mercadopago.com/ticket/123456789")
        .createdAt(OffsetDateTime.now())
        .build();

    when(paymentRepository.save(any(Payment.class))).thenReturn(savedEntity);

    PaymentResponseDTO response = paymentService.createPixPayment(order.getId(), customer.getEmail());

    assertThat(response).isNotNull();
    assertThat(response.externalId()).isEqualTo("123456789");
    assertThat(response.paymentMethod()).isEqualTo(PaymentMethod.PIX);
    assertThat(response.status()).isEqualTo(PaymentStatus.PENDING);
    assertThat(response.qrCode()).isEqualTo("00020126580014br.gov.bcb.pix...");
    assertThat(response.qrCodeBase64()).isEqualTo("iVBORw0KGgoAAAANSUhEUgAA...");
    assertThat(response.amount()).isEqualTo(new BigDecimal("49.90"));

    verify(paymentRepository, times(1)).save(any(Payment.class));
  }

  @Test
  @DisplayName("Should create Credit Card payment successfully and transition order to PAID when approved")
  void shouldCreateCardPaymentSuccessfully() throws Exception {
    when(orderRepository.findById(order.getId())).thenReturn(Optional.of(order));

    com.mercadopago.resources.payment.Payment mpPayment = mock(com.mercadopago.resources.payment.Payment.class);
    when(mpPayment.getId()).thenReturn(987654321L);
    when(mpPayment.getStatus()).thenReturn("approved");

    com.mercadopago.resources.payment.PaymentCard card = mock(com.mercadopago.resources.payment.PaymentCard.class);
    when(card.getLastFourDigits()).thenReturn("1234");
    when(mpPayment.getCard()).thenReturn(card);

    when(paymentClient.create(any(PaymentCreateRequest.class))).thenReturn(mpPayment);

    Payment savedEntity = Payment.builder()
        .id(UUID.randomUUID())
        .order(order)
        .externalId("987654321")
        .paymentMethod(PaymentMethod.CREDIT_CARD)
        .status(PaymentStatus.APPROVED)
        .amount(order.getTotal())
        .installments(2)
        .cardLastFour("1234")
        .cardBrand("master")
        .createdAt(OffsetDateTime.now())
        .build();

    when(paymentRepository.save(any(Payment.class))).thenReturn(savedEntity);

    CardPaymentRequestDTO request = new CardPaymentRequestDTO("token-123", 2, "master", null);
    PaymentResponseDTO response = paymentService.createCardPayment(order.getId(), customer.getEmail(), request);

    assertThat(response).isNotNull();
    assertThat(response.externalId()).isEqualTo("987654321");
    assertThat(response.paymentMethod()).isEqualTo(PaymentMethod.CREDIT_CARD);
    assertThat(response.status()).isEqualTo(PaymentStatus.APPROVED);
    assertThat(response.installments()).isEqualTo(2);
    assertThat(response.cardLastFour()).isEqualTo("1234");
    assertThat(response.cardBrand()).isEqualTo("master");

    verify(paymentRepository, times(1)).save(any(Payment.class));
    verify(orderService, times(1)).updateStatus(order.getId(), OrderStatus.PAID);
  }
  void shouldReturnExistingPendingPayment() {
    when(orderRepository.findById(order.getId())).thenReturn(Optional.of(order));

    Payment existing = Payment.builder()
        .id(UUID.randomUUID())
        .order(order)
        .externalId("987654321")
        .paymentMethod(PaymentMethod.PIX)
        .status(PaymentStatus.PENDING)
        .amount(order.getTotal())
        .qrCode("existing-pix-qr")
        .qrCodeBase64("existing-qr-base64")
        .createdAt(OffsetDateTime.now())
        .build();

    when(paymentRepository.findFirstByOrderIdOrderByCreatedAtDesc(order.getId()))
        .thenReturn(Optional.of(existing));

    PaymentResponseDTO response = paymentService.createPixPayment(order.getId(), customer.getEmail());

    assertThat(response).isNotNull();
    assertThat(response.externalId()).isEqualTo("987654321");
    assertThat(response.qrCode()).isEqualTo("existing-pix-qr");

    verifyNoInteractions(paymentClient);
  }

  @Test
  @DisplayName("Should throw AccessDeniedException when unauthenticated or different customer attempts to pay")
  void shouldThrowWhenCustomerIsNotOrderOwner() {
    when(orderRepository.findById(order.getId())).thenReturn(Optional.of(order));

    assertThatThrownBy(() -> paymentService.createPixPayment(order.getId(), "outro.usuario@email.com"))
        .isInstanceOf(AccessDeniedException.class)
        .hasMessageContaining("User is not authorized to create payment for this order");
  }

  @Test
  @DisplayName("Should throw BusinessException when order is not in CREATED status")
  void shouldThrowWhenOrderStatusIsNotCreated() {
    order.setStatus(OrderStatus.PAID);
    when(orderRepository.findById(order.getId())).thenReturn(Optional.of(order));

    assertThatThrownBy(() -> paymentService.createPixPayment(order.getId(), customer.getEmail()))
        .isInstanceOf(BusinessException.class)
        .hasMessageContaining("Cannot initiate payment: Order is in status 'PAID'");
  }

  @Test
  @DisplayName("Should allow customer, restaurant owner, and admin to retrieve payment details")
  void shouldAllowAuthorizedRolesToGetPayment() {
    Payment payment = Payment.builder()
        .id(UUID.randomUUID())
        .order(order)
        .externalId("123")
        .paymentMethod(PaymentMethod.PIX)
        .status(PaymentStatus.PENDING)
        .amount(order.getTotal())
        .build();

    when(orderRepository.findById(order.getId())).thenReturn(Optional.of(order));
    when(paymentRepository.findFirstByOrderIdOrderByCreatedAtDesc(order.getId())).thenReturn(Optional.of(payment));

    // 1. Customer
    PaymentResponseDTO customerResult = paymentService.getPaymentByOrderId(order.getId(), customer.getEmail(), false);
    assertThat(customerResult).isNotNull();

    // 2. Restaurant Owner
    PaymentResponseDTO ownerResult = paymentService.getPaymentByOrderId(order.getId(), restaurantOwner.getEmail(), false);
    assertThat(ownerResult).isNotNull();

    // 3. Admin
    PaymentResponseDTO adminResult = paymentService.getPaymentByOrderId(order.getId(), "admin@foodrush.com", true);
    assertThat(adminResult).isNotNull();

    // 4. Unauthorized user
    assertThatThrownBy(() -> paymentService.getPaymentByOrderId(order.getId(), "hacker@email.com", false))
        .isInstanceOf(AccessDeniedException.class);
  }

  @Test
  @DisplayName("Should process Mercado Pago webhook and transition Order to PAID when approved")
  void shouldProcessWebhookApprovedAndTransitionOrderToPaid() throws Exception {
    String paymentIdStr = "555123456";
    com.mercadopago.resources.payment.Payment mpPayment = mock(com.mercadopago.resources.payment.Payment.class);
    when(mpPayment.getId()).thenReturn(555123456L);
    when(mpPayment.getStatus()).thenReturn("approved");
    when(paymentClient.get(555123456L)).thenReturn(mpPayment);

    Payment payment = Payment.builder()
        .id(UUID.randomUUID())
        .order(order)
        .externalId(paymentIdStr)
        .paymentMethod(PaymentMethod.PIX)
        .status(PaymentStatus.PENDING)
        .amount(order.getTotal())
        .build();

    when(paymentRepository.findByExternalIdWithOrder(paymentIdStr)).thenReturn(Optional.of(payment));

    MercadoPagoWebhookRequestDTO payload = new MercadoPagoWebhookRequestDTO(
        "payment.updated",
        "payment",
        new MercadoPagoWebhookRequestDTO.WebhookData(paymentIdStr),
        "2026-11-13T23:00:00Z",
        555123456L,
        true,
        123456789L
    );

    boolean processed = paymentService.processWebhookNotification(null, paymentIdStr, payload);

    assertThat(processed).isTrue();
    assertThat(payment.getStatus()).isEqualTo(PaymentStatus.APPROVED);
    verify(paymentRepository, times(1)).save(payment);
    verify(orderService, times(1)).updateStatus(order.getId(), OrderStatus.PAID);
  }

  @Test
  @DisplayName("Should handle webhook for rejected payment without transitioning order to PAID")
  void shouldHandleWebhookRejectedPayment() throws Exception {
    String paymentIdStr = "999888777";
    com.mercadopago.resources.payment.Payment mpPayment = mock(com.mercadopago.resources.payment.Payment.class);
    when(mpPayment.getId()).thenReturn(999888777L);
    when(mpPayment.getStatus()).thenReturn("rejected");
    when(paymentClient.get(999888777L)).thenReturn(mpPayment);

    Payment payment = Payment.builder()
        .id(UUID.randomUUID())
        .order(order)
        .externalId(paymentIdStr)
        .paymentMethod(PaymentMethod.PIX)
        .status(PaymentStatus.PENDING)
        .amount(order.getTotal())
        .build();

    when(paymentRepository.findByExternalIdWithOrder(paymentIdStr)).thenReturn(Optional.of(payment));

    boolean processed = paymentService.processWebhookNotification("payment", paymentIdStr, null);

    assertThat(processed).isTrue();
    assertThat(payment.getStatus()).isEqualTo(PaymentStatus.REJECTED);
    verify(paymentRepository, times(1)).save(payment);
    verify(orderService, never()).updateStatus(any(), any());
  }

  @Test
  @DisplayName("Should retry without application_fee when Mercado Pago returns error 2059")
  void shouldRetryWithoutApplicationFeeWhenRejected() throws Exception {
    when(orderRepository.findById(order.getId())).thenReturn(Optional.of(order));

    restaurant.setMpConnected(true);
    restaurant.setMpAccessToken("APP_USR-fake-seller-token");
    restaurant.setCommissionRate(new BigDecimal("10.00"));

    com.mercadopago.net.MPResponse badResponse = mock(com.mercadopago.net.MPResponse.class);
    when(badResponse.getContent()).thenReturn("{\"message\":\"You cannot use application_fee with this payment.\"}");
    MPApiException mpApiException = new MPApiException("Bad request", badResponse);

    com.mercadopago.resources.payment.Payment mpSuccessPayment = mock(com.mercadopago.resources.payment.Payment.class);
    when(mpSuccessPayment.getId()).thenReturn(999111L);
    when(mpSuccessPayment.getStatus()).thenReturn("pending");

    com.mercadopago.resources.payment.PaymentPointOfInteraction poi = mock(com.mercadopago.resources.payment.PaymentPointOfInteraction.class);
    com.mercadopago.resources.payment.PaymentTransactionData tx = mock(com.mercadopago.resources.payment.PaymentTransactionData.class);
    when(tx.getQrCode()).thenReturn("retry-pix-qr");
    when(tx.getQrCodeBase64()).thenReturn("retry-pix-qr-base64");
    when(poi.getTransactionData()).thenReturn(tx);
    when(mpSuccessPayment.getPointOfInteraction()).thenReturn(poi);

    when(paymentClient.create(any(PaymentCreateRequest.class), any()))
        .thenThrow(mpApiException);
    when(paymentClient.create(any(PaymentCreateRequest.class)))
        .thenReturn(mpSuccessPayment);

    Payment savedEntity = Payment.builder()
        .id(UUID.randomUUID())
        .order(order)
        .externalId("999111")
        .paymentMethod(PaymentMethod.PIX)
        .status(PaymentStatus.PENDING)
        .amount(order.getTotal())
        .qrCode("retry-pix-qr")
        .qrCodeBase64("retry-pix-qr-base64")
        .build();
    when(paymentRepository.save(any(Payment.class))).thenReturn(savedEntity);

    PaymentResponseDTO response = paymentService.createPixPayment(order.getId(), customer.getEmail());

    assertThat(response).isNotNull();
    assertThat(response.qrCode()).isEqualTo("retry-pix-qr");
    verify(paymentClient, times(1)).create(any(PaymentCreateRequest.class), any());
    verify(paymentClient, times(1)).create(any(PaymentCreateRequest.class));
  }

  @Test
  @DisplayName("Should generate Mercado Pago OAuth authorize URL with encoded redirect URI")
  void shouldGenerateMpConnectAuthorizeUrl() {
    ReflectionTestUtils.setField(paymentService, "clientId", "1234567890");
    ReflectionTestUtils.setField(paymentService, "redirectUri", "https://food-rush-web.vercel.app/profile");
    when(restaurantRepository.findById(restaurant.getId())).thenReturn(Optional.of(restaurant));

    String url = paymentService.getMpConnectAuthorizeUrl(restaurant.getId(), restaurantOwner.getEmail());

    assertThat(url).contains("https://auth.mercadopago.com/authorization");
    assertThat(url).contains("client_id=1234567890");
    assertThat(url).contains("state=" + restaurant.getId());
    assertThat(url).contains("redirect_uri=https%3A%2F%2Ffood-rush-web.vercel.app%2Fprofile");
  }

  @Test
  @DisplayName("Should throw BusinessException when Client ID is missing on authorize URL generation")
  void shouldThrowWhenClientIdIsMissing() {
    ReflectionTestUtils.setField(paymentService, "clientId", "");
    when(restaurantRepository.findById(restaurant.getId())).thenReturn(Optional.of(restaurant));

    assertThatThrownBy(() -> paymentService.getMpConnectAuthorizeUrl(restaurant.getId(), restaurantOwner.getEmail()))
        .isInstanceOf(BusinessException.class)
        .hasMessageContaining("MERCADOPAGO_CLIENT_ID");
  }

  @Test
  @DisplayName("Should exchange OAuth code and persist seller tokens and collector ID on restaurant")
  void shouldConnectMpAccountUsingOAuthCode() {
    ReflectionTestUtils.setField(paymentService, "redirectUri", "https://food-rush-web.vercel.app/profile");
    when(restaurantRepository.findById(restaurant.getId())).thenReturn(Optional.of(restaurant));

    MercadoPagoOAuthTokenResponseDTO oauthResponse = new MercadoPagoOAuthTokenResponseDTO(
        "APP_USR-seller-access-token",
        "bearer",
        15552000L,
        "offline_access read write",
        987654321L,
        "TG-seller-refresh-token",
        "APP_USR-seller-public-key",
        true
    );
    when(mercadoPagoOAuthClient.exchangeAuthorizationCode("TG-auth-code-123", "https://food-rush-web.vercel.app/profile"))
        .thenReturn(oauthResponse);
    when(restaurantRepository.save(any(Restaurant.class))).thenAnswer(inv -> inv.getArgument(0));

    MpConnectCallbackRequestDTO request = new MpConnectCallbackRequestDTO(restaurant.getId(), "TG-auth-code-123", null);
    RestaurantResponseDTO result = paymentService.connectMpAccount(request, restaurantOwner.getEmail());

    assertThat(result).isNotNull();
    assertThat(restaurant.getMpConnected()).isTrue();
    assertThat(restaurant.getMpAccessToken()).isEqualTo("APP_USR-seller-access-token");
    assertThat(restaurant.getMpRefreshToken()).isEqualTo("TG-seller-refresh-token");
    assertThat(restaurant.getMpCollectorId()).isEqualTo("987654321");
    assertThat(restaurant.getMpConnectedAt()).isNotNull();
    verify(restaurantRepository, times(1)).save(restaurant);
  }

  @Test
  @DisplayName("Should throw BusinessException when neither OAuth code nor collectorId is provided")
  void shouldThrowWhenConnectCallbackHasNoCodeOrCollectorId() {
    when(restaurantRepository.findById(restaurant.getId())).thenReturn(Optional.of(restaurant));

    MpConnectCallbackRequestDTO request = new MpConnectCallbackRequestDTO(restaurant.getId(), "   ", null);

    assertThatThrownBy(() -> paymentService.connectMpAccount(request, restaurantOwner.getEmail()))
        .isInstanceOf(BusinessException.class)
        .hasMessageContaining("Authorization code is required");
  }

  @Test
  @DisplayName("Should query Mercado Pago webhook using seller access token for split payments")
  void shouldQueryWebhookWithSellerTokenWhenRestaurantIsConnected() throws Exception {
    String paymentIdStr = "777666555";
    restaurant.setMpConnected(true);
    restaurant.setMpAccessToken("APP_USR-seller-token");

    Payment payment = Payment.builder()
        .id(UUID.randomUUID())
        .order(order)
        .externalId(paymentIdStr)
        .paymentMethod(PaymentMethod.PIX)
        .status(PaymentStatus.PENDING)
        .amount(order.getTotal())
        .build();

    when(paymentRepository.findByExternalIdWithOrder(paymentIdStr)).thenReturn(Optional.of(payment));

    com.mercadopago.resources.payment.Payment mpPayment = mock(com.mercadopago.resources.payment.Payment.class);
    when(mpPayment.getId()).thenReturn(777666555L);
    when(mpPayment.getStatus()).thenReturn("approved");
    when(paymentClient.get(eq(777666555L), any())).thenReturn(mpPayment);

    boolean processed = paymentService.processWebhookNotification("payment", paymentIdStr, null);

    assertThat(processed).isTrue();
    assertThat(payment.getStatus()).isEqualTo(PaymentStatus.APPROVED);
    verify(paymentClient, times(1)).get(eq(777666555L), any());
    verify(orderService, times(1)).updateStatus(order.getId(), OrderStatus.PAID);
  }

  @Test
  @DisplayName("Should automatically close restaurant and preserve image/banner URLs when disconnecting Mercado Pago account")
  void shouldCloseRestaurantWhenDisconnectingMpAccount() {
    restaurant.setIsOpen(true);
    restaurant.setMpConnected(true);
    restaurant.setMpCollectorId("123456");
    restaurant.setMpAccessToken("APP_USR-seller-token");
    restaurant.setMpRefreshToken("TG-refresh-token");
    restaurant.setImageKey("restaurants/logo.webp");
    restaurant.setBannerKey("restaurant-banners/banner.webp");

    when(restaurantRepository.findById(restaurant.getId())).thenReturn(Optional.of(restaurant));
    when(restaurantRepository.save(any(Restaurant.class))).thenAnswer(inv -> inv.getArgument(0));
    when(storageService.generatePresignedUrl("restaurants/logo.webp")).thenReturn("https://cdn.example.com/logo.webp");
    when(storageService.generatePresignedUrl("restaurant-banners/banner.webp")).thenReturn("https://cdn.example.com/banner.webp");

    RestaurantResponseDTO response = paymentService.disconnectMpAccount(restaurant.getId(), restaurantOwner.getEmail());

    assertThat(response.mpConnected()).isFalse();
    assertThat(response.isOpen()).isFalse();
    assertThat(response.imageUrl()).isEqualTo("https://cdn.example.com/logo.webp");
    assertThat(response.bannerUrl()).isEqualTo("https://cdn.example.com/banner.webp");
    assertThat(restaurant.getMpAccessToken()).isNull();
    assertThat(restaurant.getMpRefreshToken()).isNull();
    assertThat(restaurant.getMpCollectorId()).isNull();
    verify(restaurantRepository, times(1)).save(restaurant);
  }
}
