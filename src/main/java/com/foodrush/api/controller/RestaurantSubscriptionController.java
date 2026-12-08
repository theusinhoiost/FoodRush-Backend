package com.foodrush.api.controller;

import com.foodrush.api.dto.response.RestaurantBillingResponseDTO;
import com.foodrush.api.dto.response.RestaurantInvoiceResponseDTO;
import com.foodrush.api.service.RestaurantSubscriptionService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.security.Principal;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/restaurants/{restaurantId}/billing")
@RequiredArgsConstructor
@Tag(
    name = "Restaurant Billing",
    description = "Subscription plan, 30-day free trial status, and monthly Pix invoice generation"
)
public class RestaurantSubscriptionController {

  private final RestaurantSubscriptionService subscriptionService;

  @GetMapping
  @Operation(
      summary = "Get restaurant billing plan, trial days and invoices",
      security = @SecurityRequirement(name = "bearerAuth")
  )
  public ResponseEntity<RestaurantBillingResponseDTO> getBilling(
      @PathVariable UUID restaurantId,
      Principal principal
  ) {
    String email = principal != null ? principal.getName() : null;
    return ResponseEntity.ok(subscriptionService.getBillingSummary(restaurantId, email));
  }

  @PostMapping("/pix-invoice")
  @Operation(
      summary = "Generate a monthly subscription Pix invoice",
      security = @SecurityRequirement(name = "bearerAuth")
  )
  public ResponseEntity<RestaurantInvoiceResponseDTO> generateMonthlyPixInvoice(
      @PathVariable UUID restaurantId,
      Principal principal
  ) {
    String email = principal != null ? principal.getName() : null;
    return ResponseEntity.ok(subscriptionService.generateMonthlyPixInvoice(restaurantId, email));
  }
}
