package com.foodrush.api.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.foodrush.api.dto.request.CardPaymentRequestDTO;
import com.foodrush.api.dto.request.MercadoPagoWebhookRequestDTO;
import com.foodrush.api.dto.response.PaymentResponseDTO;
import com.foodrush.api.enums.PaymentMethod;
import com.foodrush.api.enums.PaymentStatus;
import com.foodrush.api.security.MercadoPagoWebhookSignatureValidator;
import com.foodrush.api.service.PaymentService;
import java.math.BigDecimal;
import java.security.Principal;
import java.time.OffsetDateTime;
import java.util.Collections;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

@ExtendWith(MockitoExtension.class)
class PaymentControllerTest {

  @Mock
  private PaymentService paymentService;

  @Mock
  private MercadoPagoWebhookSignatureValidator webhookSignatureValidator;

  @InjectMocks
  private PaymentController paymentController;

  @Test
  @DisplayName("POST /payments/orders/{orderId}/pix should return 201 Created with payment details")
  void shouldCreatePixPaymentSuccessfully() {
    UUID orderId = UUID.randomUUID();
    Principal principal = () -> "cliente@email.com";

    PaymentResponseDTO responseDTO = new PaymentResponseDTO(
        UUID.randomUUID(),
        orderId,
        "123456",
        PaymentMethod.PIX,
        PaymentStatus.PENDING,
        new BigDecimal("59.90"),
        null,
        null,
        null,
        "000201...",
        "base64...",
        "https://ticket.url",
        OffsetDateTime.now()
    );

    when(paymentService.createPixPayment(orderId, "cliente@email.com")).thenReturn(responseDTO);

    ResponseEntity<PaymentResponseDTO> response = paymentController.createPixPayment(orderId, principal);

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
    assertThat(response.getBody()).isNotNull();
    assertThat(response.getBody().orderId()).isEqualTo(orderId);
    assertThat(response.getBody().paymentMethod()).isEqualTo(PaymentMethod.PIX);
    assertThat(response.getBody().qrCode()).isEqualTo("000201...");
  }

  @Test
  @DisplayName("POST /payments/orders/{orderId}/card should return 201 Created with card payment details")
  void shouldCreateCardPaymentSuccessfully() {
    UUID orderId = UUID.randomUUID();
    Principal principal = () -> "cliente@email.com";
    CardPaymentRequestDTO request = new CardPaymentRequestDTO("token-123", 1, "visa", null);

    PaymentResponseDTO responseDTO = new PaymentResponseDTO(
        UUID.randomUUID(),
        orderId,
        "987654",
        PaymentMethod.CREDIT_CARD,
        PaymentStatus.APPROVED,
        new BigDecimal("59.90"),
        1,
        "4242",
        "visa",
        null,
        null,
        null,
        OffsetDateTime.now()
    );

    when(paymentService.createCardPayment(eq(orderId), eq("cliente@email.com"), any(CardPaymentRequestDTO.class)))
        .thenReturn(responseDTO);

    ResponseEntity<PaymentResponseDTO> response = paymentController.createCardPayment(orderId, request, principal);

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
    assertThat(response.getBody()).isNotNull();
    assertThat(response.getBody().paymentMethod()).isEqualTo(PaymentMethod.CREDIT_CARD);
    assertThat(response.getBody().cardLastFour()).isEqualTo("4242");
  }

  @Test
  @DisplayName("GET /payments/orders/{orderId} should return 200 OK with payment details")
  void shouldGetPaymentByOrderId() {
    UUID orderId = UUID.randomUUID();
    Principal principal = () -> "cliente@email.com";
    Authentication authentication = mock(Authentication.class);
    doReturn(Collections.singletonList(new SimpleGrantedAuthority("ROLE_CLIENT")))
        .when(authentication).getAuthorities();

    PaymentResponseDTO responseDTO = new PaymentResponseDTO(
        UUID.randomUUID(),
        orderId,
        "123456",
        PaymentMethod.PIX,
        PaymentStatus.APPROVED,
        new BigDecimal("59.90"),
        null,
        null,
        null,
        "000201...",
        "base64...",
        "https://ticket.url",
        OffsetDateTime.now()
    );

    when(paymentService.getPaymentByOrderId(orderId, "cliente@email.com", false)).thenReturn(responseDTO);

    ResponseEntity<PaymentResponseDTO> response = paymentController.getPaymentByOrderId(orderId, principal, authentication);

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
    assertThat(response.getBody()).isNotNull();
    assertThat(response.getBody().status()).isEqualTo(PaymentStatus.APPROVED);
  }

  @Test
  @DisplayName("GET /payments/config should return 200 OK with public key and allowQuickConnect flag")
  void shouldGetPaymentConfig() {
    when(paymentService.getPublicKey()).thenReturn("TEST-PUBLIC-KEY");
    when(paymentService.isAllowQuickConnect()).thenReturn(false);

    ResponseEntity<Map<String, Object>> response = paymentController.getPaymentConfig();

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
    assertThat(response.getBody()).isNotNull();
    assertThat(response.getBody().get("publicKey")).isEqualTo("TEST-PUBLIC-KEY");
    assertThat(response.getBody().get("allowQuickConnect")).isEqualTo(false);
  }

  @Test
  @DisplayName("POST /payments/webhook should return 200 OK after delegating to PaymentService")
  void shouldHandleWebhookSuccessfully() {
    MercadoPagoWebhookRequestDTO payload = new MercadoPagoWebhookRequestDTO(
        "payment.updated",
        "payment",
        new MercadoPagoWebhookRequestDTO.WebhookData("987654"),
        "2026-11-13T23:00:00Z",
        123L,
        true,
        456L
    );
    when(webhookSignatureValidator.isValid("ts=1,v1=ok", "req-1", "987654")).thenReturn(true);

    ResponseEntity<Void> response =
        paymentController.handleWebhook(payload, "payment", "987654", "987654", "ts=1,v1=ok", "req-1");

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
    verify(paymentService, times(1)).processWebhookNotification(eq("payment"), eq("987654"), eq(payload));
  }

  @Test
  @DisplayName("POST /payments/webhook should return 401 Unauthorized when x-signature is invalid")
  void shouldRejectWebhookWithInvalidSignature() {
    MercadoPagoWebhookRequestDTO payload = new MercadoPagoWebhookRequestDTO(
        "payment.updated",
        "payment",
        new MercadoPagoWebhookRequestDTO.WebhookData("987654"),
        "2026-11-13T23:00:00Z",
        123L,
        true,
        456L
    );
    when(webhookSignatureValidator.isValid("ts=1,v1=bad", "req-1", "987654")).thenReturn(false);

    ResponseEntity<Void> response =
        paymentController.handleWebhook(payload, "payment", "987654", "987654", "ts=1,v1=bad", "req-1");

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    verify(paymentService, never()).processWebhookNotification(any(), any(), any());
  }
}
