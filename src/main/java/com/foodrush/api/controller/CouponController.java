package com.foodrush.api.controller;

import com.foodrush.api.dto.request.CouponRequestDTO;
import com.foodrush.api.dto.request.CouponValidateRequestDTO;
import com.foodrush.api.dto.response.CouponResponseDTO;
import com.foodrush.api.dto.response.CouponValidateResponseDTO;
import com.foodrush.api.service.CouponService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.security.Principal;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/coupons")
@RequiredArgsConstructor
@Tag(name = "Coupons", description = "Restaurant and global platform discount coupons management and cart validation")
public class CouponController {

  private final CouponService couponService;

  @PostMapping("/validate")
  @PreAuthorize("isAuthenticated()")
  @Operation(
      summary = "Validate and preview a coupon code for the current cart",
      security = @SecurityRequirement(name = "bearerAuth")
  )
  public ResponseEntity<CouponValidateResponseDTO> validate(
      @Valid @RequestBody CouponValidateRequestDTO request,
      Principal principal
  ) {
    return ResponseEntity.ok(couponService.validatePreview(request, principal.getName()));
  }

  @PostMapping
  @PreAuthorize("hasAnyRole('RESTAURANT', 'ADMIN')")
  @Operation(
      summary = "Create a restaurant coupon (RESTAURANT/ADMIN) or global platform coupon (ADMIN only)",
      security = @SecurityRequirement(name = "bearerAuth")
  )
  public ResponseEntity<CouponResponseDTO> create(
      @Valid @RequestBody CouponRequestDTO request,
      Principal principal,
      Authentication authentication
  ) {
    CouponResponseDTO created = couponService.create(request, principal.getName(), isAdmin(authentication));
    return ResponseEntity.status(HttpStatus.CREATED).body(created);
  }

  @GetMapping("/restaurant/{restaurantId}")
  @PreAuthorize("hasAnyRole('RESTAURANT', 'ADMIN')")
  @Operation(
      summary = "List coupons belonging to a restaurant",
      security = @SecurityRequirement(name = "bearerAuth")
  )
  public ResponseEntity<List<CouponResponseDTO>> listForRestaurant(
      @PathVariable UUID restaurantId,
      Principal principal,
      Authentication authentication
  ) {
    return ResponseEntity.ok(
        couponService.listForRestaurant(restaurantId, principal.getName(), isAdmin(authentication))
    );
  }

  @GetMapping("/admin")
  @PreAuthorize("hasRole('ADMIN')")
  @Operation(
      summary = "List all platform and restaurant coupons (ADMIN only)",
      security = @SecurityRequirement(name = "bearerAuth")
  )
  public ResponseEntity<List<CouponResponseDTO>> listAllForAdmin() {
    return ResponseEntity.ok(couponService.listAllForAdmin());
  }

  @PatchMapping("/{id}/toggle-active")
  @PreAuthorize("hasAnyRole('RESTAURANT', 'ADMIN')")
  @Operation(
      summary = "Toggle coupon active/paused status",
      security = @SecurityRequirement(name = "bearerAuth")
  )
  public ResponseEntity<CouponResponseDTO> toggleActive(
      @PathVariable UUID id,
      Principal principal,
      Authentication authentication
  ) {
    return ResponseEntity.ok(couponService.toggleActive(id, principal.getName(), isAdmin(authentication)));
  }

  @DeleteMapping("/{id}")
  @PreAuthorize("hasAnyRole('RESTAURANT', 'ADMIN')")
  @Operation(
      summary = "Delete a coupon",
      security = @SecurityRequirement(name = "bearerAuth")
  )
  public ResponseEntity<Void> delete(
      @PathVariable UUID id,
      Principal principal,
      Authentication authentication
  ) {
    couponService.delete(id, principal.getName(), isAdmin(authentication));
    return ResponseEntity.noContent().build();
  }

  private boolean isAdmin(Authentication authentication) {
    return authentication != null && authentication.getAuthorities().stream()
        .anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
  }
}
