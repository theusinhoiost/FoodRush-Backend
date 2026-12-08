package com.foodrush.api.controller;

import com.foodrush.api.dto.request.AdminUpdateBillingRequestDTO;
import com.foodrush.api.dto.request.AdminUpdateCommissionRequestDTO;
import com.foodrush.api.dto.response.AdminMetricsResponseDTO;
import com.foodrush.api.dto.response.AdminRestaurantResponseDTO;
import com.foodrush.api.dto.response.AdminUserResponseDTO;
import com.foodrush.api.dto.response.PageResponseDTO;
import com.foodrush.api.enums.RoleType;
import com.foodrush.api.service.AdminService;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/admin")
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN')")
public class AdminController {

  private final AdminService adminService;

  @GetMapping("/restaurants")
  public ResponseEntity<List<AdminRestaurantResponseDTO>> getAllRestaurants() {
    return ResponseEntity.ok(adminService.getAllRestaurants());
  }

  @GetMapping("/restaurants/paged")
  public ResponseEntity<PageResponseDTO<AdminRestaurantResponseDTO>> getRestaurantsPaged(
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "20") int size
  ) {
    return ResponseEntity.ok(adminService.getRestaurantsPaged(page, size));
  }

  @PatchMapping("/restaurants/{id}/commission")
  public ResponseEntity<AdminRestaurantResponseDTO> updateCommissionRate(
      @PathVariable UUID id,
      @Valid @RequestBody AdminUpdateCommissionRequestDTO request
  ) {
    return ResponseEntity.ok(adminService.updateCommissionRate(id, request));
  }

  @PatchMapping("/restaurants/{id}/billing")
  public ResponseEntity<AdminRestaurantResponseDTO> updateBilling(
      @PathVariable UUID id,
      @Valid @RequestBody AdminUpdateBillingRequestDTO request
  ) {
    return ResponseEntity.ok(adminService.updateBilling(id, request));
  }

  @PostMapping("/restaurants/{id}/extend-trial")
  public ResponseEntity<AdminRestaurantResponseDTO> extendTrial(
      @PathVariable UUID id,
      @RequestParam(defaultValue = "30") int days
  ) {
    return ResponseEntity.ok(adminService.extendTrial(id, days));
  }

  @GetMapping("/users")
  public ResponseEntity<List<AdminUserResponseDTO>> getAllUsers() {
    return ResponseEntity.ok(adminService.getAllUsers());
  }

  @GetMapping("/users/paged")
  public ResponseEntity<PageResponseDTO<AdminUserResponseDTO>> getUsersPaged(
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "20") int size,
      @RequestParam(required = false) RoleType role
  ) {
    return ResponseEntity.ok(adminService.getUsersPaged(page, size, role));
  }

  @PatchMapping("/users/{id}/toggle-status")
  public ResponseEntity<AdminUserResponseDTO> toggleUserStatus(@PathVariable UUID id) {
    return ResponseEntity.ok(adminService.toggleUserStatus(id));
  }

  @GetMapping("/metrics")
  public ResponseEntity<AdminMetricsResponseDTO> getMetrics() {
    return ResponseEntity.ok(adminService.getMetrics());
  }
}
