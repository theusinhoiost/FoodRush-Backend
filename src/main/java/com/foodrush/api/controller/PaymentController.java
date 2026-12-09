package com.foodrush.api.controller;

import com.foodrush.api.dto.request.CardPaymentRequestDTO;
import com.foodrush.api.dto.request.MercadoPagoWebhookRequestDTO;
import com.foodrush.api.dto.request.MpConnectCallbackRequestDTO;
import com.foodrush.api.dto.response.PaymentResponseDTO;
import com.foodrush.api.dto.response.RestaurantResponseDTO;
import com.foodrush.api.security.MercadoPagoWebhookSignatureValidator;
import com.foodrush.api.service.PaymentService;
import jakarta.validation.Valid;
import java.util.Map;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.security.Principal;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@Slf4j
@RestController
@RequestMapping("/payments")
@RequiredArgsConstructor
@Tag(
    name = "Payments",
    description = "Endpoints for generating Pix QR codes with Mercado Pago and handling webhook status notifications"
)
public class PaymentController {

  private final PaymentService paymentService;
  private final MercadoPagoWebhookSignatureValidator webhookSignatureValidator;

  @PostMapping("/orders/{orderId}/pix")
  @PreAuthorize("hasAnyRole('CLIENT', 'ADMIN')")
  @Operation(
      summary = "Generate Pix Payment for an Order",
      description = "Generates a Mercado Pago Pix QR code (base64) and Pix Copia e Cola payload for an order in CREATED state.",
      security = @SecurityRequirement(name = "bearerAuth")
  )
  @ApiResponses(value = {
      @ApiResponse(responseCode = "201", description = "Pix payment generated successfully",
          content = @Content(mediaType = "application/json", schema = @Schema(implementation = PaymentResponseDTO.class))),
      @ApiResponse(responseCode = "400", description = "Order is not in valid status or payment failed",
          content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class))),
      @ApiResponse(responseCode = "403", description = "User is not owner of the order",
          content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class))),
      @ApiResponse(responseCode = "404", description = "Order not found",
          content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
  })
  public ResponseEntity<PaymentResponseDTO> createPixPayment(
      @PathVariable UUID orderId,
      Principal principal
  ) {
    PaymentResponseDTO response = paymentService.createPixPayment(orderId, principal.getName());
    return ResponseEntity.status(HttpStatus.CREATED).body(response);
  }

  @PostMapping("/orders/{orderId}/card")
  @PreAuthorize("hasAnyRole('CLIENT', 'ADMIN')")
  @Operation(
      summary = "Pay Order with Credit Card",
      description = "Processes a tokenized credit card payment with Mercado Pago for an order in CREATED state.",
      security = @SecurityRequirement(name = "bearerAuth")
  )
  @ApiResponses(value = {
      @ApiResponse(responseCode = "201", description = "Card payment processed successfully",
          content = @Content(mediaType = "application/json", schema = @Schema(implementation = PaymentResponseDTO.class))),
      @ApiResponse(responseCode = "400", description = "Order is not in valid status or payment failed",
          content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class))),
      @ApiResponse(responseCode = "403", description = "User is not owner of the order",
          content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class))),
      @ApiResponse(responseCode = "404", description = "Order not found",
          content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
  })
  public ResponseEntity<PaymentResponseDTO> createCardPayment(
      @PathVariable UUID orderId,
      @Valid @RequestBody CardPaymentRequestDTO request,
      Principal principal
  ) {
    PaymentResponseDTO response = paymentService.createCardPayment(orderId, principal.getName(), request);
    return ResponseEntity.status(HttpStatus.CREATED).body(response);
  }

  @GetMapping("/config")
  @Operation(
      summary = "Get Public Payment Configuration",
      description = "Retrieves public credentials needed by frontend SDKs (e.g. Mercado Pago Public Key) and sandbox flags. Public endpoint."
  )
  public ResponseEntity<Map<String, Object>> getPaymentConfig() {
    return ResponseEntity.ok(Map.of(
        "publicKey", paymentService.getPublicKey() != null ? paymentService.getPublicKey() : "",
        "allowQuickConnect", paymentService.isAllowQuickConnect()
    ));
  }

  @GetMapping("/orders/{orderId}")
  @Operation(
      summary = "Get Payment Details by Order ID",
      description = "Retrieves current payment status and Pix QR codes for a specific order.",
      security = @SecurityRequirement(name = "bearerAuth")
  )
  @ApiResponses(value = {
      @ApiResponse(responseCode = "200", description = "Payment details retrieved successfully",
          content = @Content(mediaType = "application/json", schema = @Schema(implementation = PaymentResponseDTO.class))),
      @ApiResponse(responseCode = "403", description = "User is not authorized to view payment for this order",
          content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class))),
      @ApiResponse(responseCode = "404", description = "Order or payment not found",
          content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
  })
  public ResponseEntity<PaymentResponseDTO> getPaymentByOrderId(
      @PathVariable UUID orderId,
      Principal principal,
      Authentication authentication
  ) {
    boolean isAdmin = authentication != null && authentication.getAuthorities().stream()
        .anyMatch(a -> a.getAuthority().equals("ROLE_ADMIN"));
    PaymentResponseDTO response = paymentService.getPaymentByOrderId(orderId, principal.getName(), isAdmin);
    return ResponseEntity.ok(response);
  }

  @GetMapping("/connect/authorize-url")
  @PreAuthorize("hasAnyRole('RESTAURANT', 'ADMIN')")
  @Operation(
      summary = "Get Mercado Pago OAuth Authorize URL for Restaurant",
      description = "Generates the official Mercado Pago authorization URL for a restaurant owner to connect their account for split payment.",
      security = @SecurityRequirement(name = "bearerAuth")
  )
  public ResponseEntity<Map<String, String>> getMpConnectAuthorizeUrl(
      @RequestParam UUID restaurantId,
      Principal principal
  ) {
    String url = paymentService.getMpConnectAuthorizeUrl(restaurantId, principal.getName());
    return ResponseEntity.ok(Map.of("authorizeUrl", url));
  }

  @PostMapping("/connect/quick-connect/{restaurantId}")
  @PreAuthorize("hasAnyRole('RESTAURANT', 'ADMIN')")
  @Operation(
      summary = "Quick Connect Mercado Pago Test Account (Sandbox)",
      description = "Simulates instant connection to a test Mercado Pago collector account with 1 click for development.",
      security = @SecurityRequirement(name = "bearerAuth")
  )
  public ResponseEntity<RestaurantResponseDTO> quickConnectMp(
      @PathVariable UUID restaurantId,
      Principal principal
  ) {
    RestaurantResponseDTO response = paymentService.quickConnectMpAccount(restaurantId, principal.getName());
    return ResponseEntity.ok(response);
  }

  @PostMapping("/connect/callback")
  @PreAuthorize("hasAnyRole('RESTAURANT', 'ADMIN')")
  @Operation(
      summary = "Mercado Pago OAuth Callback Connection",
      description = "Connects the restaurant's Mercado Pago account using the OAuth code or collector credentials.",
      security = @SecurityRequirement(name = "bearerAuth")
  )
  public ResponseEntity<RestaurantResponseDTO> connectMpAccount(
      @Valid @RequestBody MpConnectCallbackRequestDTO request,
      Principal principal
  ) {
    RestaurantResponseDTO response = paymentService.connectMpAccount(request, principal.getName());
    return ResponseEntity.ok(response);
  }

  @DeleteMapping("/connect/disconnect/{restaurantId}")
  @PreAuthorize("hasAnyRole('RESTAURANT', 'ADMIN')")
  @Operation(
      summary = "Disconnect Mercado Pago Account",
      description = "Disconnects the restaurant's Mercado Pago account, reverting payments to platform fallback.",
      security = @SecurityRequirement(name = "bearerAuth")
  )
  public ResponseEntity<RestaurantResponseDTO> disconnectMpAccount(
      @PathVariable UUID restaurantId,
      Principal principal
  ) {
    RestaurantResponseDTO response = paymentService.disconnectMpAccount(restaurantId, principal.getName());
    return ResponseEntity.ok(response);
  }

  @RequestMapping(value = "/webhook", method = {RequestMethod.POST, RequestMethod.GET})
  @Operation(
      summary = "Mercado Pago Webhook",
      description = "Receives asynchronous payment status update notifications sent by Mercado Pago. Public endpoint."
  )
  @ApiResponses(value = {
      @ApiResponse(responseCode = "200", description = "Notification received and processed successfully"),
      @ApiResponse(responseCode = "401", description = "Invalid or missing Mercado Pago x-signature header")
  })
  public ResponseEntity<Void> handleWebhook(
      @RequestBody(required = false) MercadoPagoWebhookRequestDTO payload,
      @Parameter(description = "Topic or event type from query parameter") @RequestParam(required = false) String topic,
      @Parameter(description = "Resource ID from query parameter") @RequestParam(required = false) String id,
      @Parameter(description = "Data ID from query parameter") @RequestParam(value = "data.id", required = false) String dataId,
      @RequestHeader(value = "x-signature", required = false) String xSignature,
      @RequestHeader(value = "x-request-id", required = false) String xRequestId
  ) {
    String resolvedId = dataId != null && !dataId.isBlank() ? dataId : id;
    String signatureDataId = (resolvedId != null && !resolvedId.isBlank())
        ? resolvedId
        : (payload != null && payload.data() != null ? payload.data().id() : null);

    if (webhookSignatureValidator != null
        && !webhookSignatureValidator.isValid(xSignature, xRequestId, signatureDataId)) {
      return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
    }

    paymentService.processWebhookNotification(topic, resolvedId, payload);
    return ResponseEntity.ok().build();
  }
}
